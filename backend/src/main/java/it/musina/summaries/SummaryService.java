package it.musina.summaries;

import it.musina.accounts.AccountModels.AccountView;
import it.musina.accounts.AccountService;
import it.musina.accounts.GroupAccountResolver;
import it.musina.imports.ImportModels.DateKind;
import it.musina.imports.ImportModels.ParsedRow;
import it.musina.imports.ImporterRegistry;
import it.musina.imports.BankOperationType;
import it.musina.imports.BankCategoryPolicy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class SummaryService {
    public record AccountCoverage(UUID id, String name, boolean archived, long missingDate) { }
    public record Slice(BankOperationType type, String label, String amount, int weight) { }
    public record MerchantSlice(BankOperationType operationType, UUID categoryId, String label, String amount, int weight, String baseCategory) { }
    public record Summary(LocalDate from, LocalDate to, DateKind dateKind, List<DateKind> availableDateKinds,
            List<AccountCoverage> accounts, long movementCount, long missingDate,
            String incoming, String outgoing, String net, List<Slice> outgoingSlices, List<MerchantSlice> merchantCategorySlices) { }
    private record Dates(UUID account, long total, long booking, long value, long operation,
            LocalDate lastBooking, LocalDate lastValue, LocalDate lastOperation) {
        long count(DateKind kind) { return switch (kind) { case BOOKING -> booking; case VALUE -> value; case OPERATION -> operation; }; }
        LocalDate last(DateKind kind) { return switch (kind) { case BOOKING -> lastBooking; case VALUE -> lastValue; case OPERATION -> lastOperation; }; }
    }
    private record Totals(long count, BigDecimal incoming, BigDecimal outgoing) { }
    private record OperationAmount(BankOperationType type, BigDecimal amount, UUID categoryId, String categoryName) { }
    private record MerchantKey(BankOperationType type, UUID id, String label) { }
    private record Breakdown(List<Slice> operations, List<MerchantSlice> merchants) { }
    private final JdbcClient jdbc;
    private final AccountService accounts;
    private final GroupAccountResolver resolver;
    private final ImporterRegistry importers;
    private final ObjectMapper json;
    public SummaryService(JdbcClient jdbc, AccountService accounts, GroupAccountResolver resolver, ImporterRegistry importers, ObjectMapper json) {
        this.jdbc = jdbc; this.accounts = accounts; this.resolver = resolver; this.importers = importers; this.json = json;
    }
    public Summary account(UUID family, UUID id, DateKind kind, LocalDate from, LocalDate to) {
        return summarize(family, List.of(accounts.account(family, id)), kind, from, to);
    }
    public Summary group(UUID family, UUID id, DateKind kind, LocalDate from, LocalDate to) {
        return summarize(family, resolver.resolve(family, id), kind, from, to);
    }
    private Summary summarize(UUID family, List<AccountView> scope, DateKind requestedKind, LocalDate from, LocalDate to) {
        if ((from == null) != (to == null) || from != null && (from.isAfter(to) || from.getYear() < 1 || to.getYear() > 9999))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervallo di date non valido");
        List<UUID> ids = scope.stream().map(AccountView::id).distinct().toList();
        List<Dates> dates = ids.isEmpty() ? List.of() : jdbc.sql("""
                SELECT account_id, count(*) AS total, count(booking_date) AS booking, count(value_date) AS value,
                count(operation_date) AS operation, max(booking_date) AS last_booking, max(value_date) AS last_value,
                max(operation_date) AS last_operation FROM movements
                WHERE family_id=:family AND account_id IN (:ids) GROUP BY account_id
                """).param("family", family).param("ids", ids).query((rs, index) -> new Dates(rs.getObject("account_id", UUID.class),
                    rs.getLong("total"), rs.getLong("booking"), rs.getLong("value"), rs.getLong("operation"),
                    rs.getObject("last_booking", LocalDate.class), rs.getObject("last_value", LocalDate.class), rs.getObject("last_operation", LocalDate.class))).list();
        List<DateKind> available = Arrays.stream(DateKind.values()).filter(k -> dates.stream().anyMatch(d -> d.count(k) > 0)).toList();
        DateKind kind = requestedKind != null ? requestedKind : available.contains(DateKind.BOOKING) ? DateKind.BOOKING
                : available.contains(DateKind.OPERATION) ? DateKind.OPERATION : available.contains(DateKind.VALUE) ? DateKind.VALUE : DateKind.BOOKING;
        if (from == null) {
            YearMonth month = dates.stream().map(d -> d.last(kind)).filter(Objects::nonNull).max(LocalDate::compareTo)
                    .map(YearMonth::from).orElseGet(() -> YearMonth.now(ZoneId.of("Europe/Rome")));
            from = month.atDay(1); to = month.atEndOfMonth();
        }
        String column = switch (kind) { case BOOKING -> "booking_date"; case VALUE -> "value_date"; case OPERATION -> "operation_date"; };
        Totals totals = ids.isEmpty() ? new Totals(0, BigDecimal.ZERO, BigDecimal.ZERO) : jdbc.sql("""
                SELECT count(*) AS total,
                coalesce(sum(CASE WHEN amount > 0 THEN amount ELSE 0 END),0) AS incoming,
                coalesce(sum(CASE WHEN amount < 0 THEN -amount ELSE 0 END),0) AS outgoing
                FROM movements WHERE family_id=:family AND account_id IN (:ids)
                AND """ + " " + column + " BETWEEN :from AND :to")
                .param("family", family).param("ids", ids).param("from", from).param("to", to)
                .query((rs, index) -> new Totals(rs.getLong("total"), rs.getBigDecimal("incoming"), rs.getBigDecimal("outgoing"))).single();
        List<AccountCoverage> coverage = scope.stream().map(a -> new AccountCoverage(a.id(), a.name(), a.archived(),
                dates.stream().filter(d -> d.account().equals(a.id())).mapToLong(d -> d.total() - d.count(kind)).sum())).toList();
        String outgoing = money(totals.outgoing());
        Breakdown breakdown = totals.outgoing().signum() > 0 ? operationSlices(family, ids, column, from, to, totals.outgoing()) : new Breakdown(List.of(), List.of());
        return new Summary(from, to, kind, available, coverage, totals.count(), coverage.stream().mapToLong(AccountCoverage::missingDate).sum(),
                money(totals.incoming()), outgoing, money(totals.incoming().subtract(totals.outgoing())),
                breakdown.operations(), breakdown.merchants());
    }

    private Breakdown operationSlices(UUID family, List<UUID> ids, String column, LocalDate from, LocalDate to, BigDecimal total) {
        var sums = new EnumMap<BankOperationType, BigDecimal>(BankOperationType.class);
        var rows = jdbc.sql("""
                SELECT m.amount,m.description,m.manual_operation_type,m.merchant_category_id,m.category_automatic,category.name AS category_name,source.payload,source.importer_id FROM movements m
                LEFT JOIN merchant_categories category ON category.family_id=m.family_id AND category.id=m.merchant_category_id
                LEFT JOIN LATERAL (
                    SELECT r.payload::text AS payload, b.importer_id FROM movement_sources s
                    JOIN import_rows r ON r.family_id=s.family_id AND r.account_id=s.account_id AND r.id=s.source_row_id
                    JOIN import_batches b ON b.family_id=r.family_id AND b.account_id=r.account_id AND b.id=r.batch_id
                    WHERE s.family_id=m.family_id AND s.account_id=m.account_id AND s.movement_id=m.id
                    ORDER BY r.batch_id,r.source_position,r.id LIMIT 1
                ) source ON true
                WHERE m.family_id=:family AND m.account_id IN (:ids) AND m.amount < 0
                AND m.
                """.stripTrailing() + column + " BETWEEN :from AND :to")
                .param("family", family).param("ids", ids).param("from", from).param("to", to)
                .query((rs, index) -> {
                    String payload = rs.getString("payload");
                    var importer = payload == null ? null : importers.require(rs.getString("importer_id"));
                    String cause = importer == null ? null : importer.cause(json.readValue(payload, ParsedRow.class));
                    String manual = rs.getString("manual_operation_type");
                    var category = BankCategoryPolicy.classify(cause, rs.getString("description"), manual == null ? null : BankOperationType.valueOf(manual), importer != null && importer.cardStatement(),
                        rs.getObject("merchant_category_id", UUID.class), rs.getString("category_name"), rs.getBoolean("category_automatic"));
                    return new OperationAmount(manual != null ? BankOperationType.valueOf(manual) : BankOperationType.recognize(cause, rs.getString("description")), rs.getBigDecimal("amount").negate(),
                            category.categoryId(), category.name());
                }).list();
        rows.forEach(row -> sums.merge(row.type(), row.amount(), BigDecimal::add));
        var entries = List.copyOf(sums.entrySet());
        int[] weights = weights(entries.stream().map(Map.Entry::getValue).toList(), total);
        var slices = new ArrayList<Slice>();
        for (int i = 0; i < entries.size(); i++) slices.add(new Slice(entries.get(i).getKey(), entries.get(i).getKey().label(), money(entries.get(i).getValue()), weights[i]));
        var merchantSums = new HashMap<MerchantKey, BigDecimal>();
        for (var row : rows)
            merchantSums.merge(new MerchantKey(null, row.categoryId(), row.categoryName() == null ? "Da categorizzare" : row.categoryName()), row.amount(), BigDecimal::add);
        var categories = merchantSums.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<MerchantKey, BigDecimal> entry) -> entry.getKey().id() == null && entry.getKey().label().equals("Da categorizzare") ? "\uffff" : entry.getKey().label(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(entry -> entry.getKey().id() == null ? "" : entry.getKey().id().toString())).toList();
        int[] categoryWeights = weights(categories.stream().map(Map.Entry::getValue).toList(), total);
        var merchants = new ArrayList<MerchantSlice>();
        for (int i = 0; i < categories.size(); i++) {
            var entry = categories.get(i);
            var key = entry.getKey();
            merchants.add(new MerchantSlice(null, key.id(), key.label(), money(entry.getValue()), categoryWeights[i], key.id() == null && !key.label().equals("Da categorizzare") ? key.label() : null));
        }
        return new Breakdown(List.copyOf(slices), List.copyOf(merchants));
    }
    private static int[] weights(List<BigDecimal> amounts, BigDecimal total) {
        int[] weights = amounts.stream().mapToInt(amount -> amount.multiply(BigDecimal.valueOf(1_000_000)).divide(total, 0, RoundingMode.DOWN).intValueExact()).toArray();
        int remainder = 1_000_000 - Arrays.stream(weights).sum();
        for (int i = 0; i < remainder; i++) weights[i]++;
        return weights;
    }
    private static String money(BigDecimal amount) { return amount.setScale(2).toPlainString(); }
}
