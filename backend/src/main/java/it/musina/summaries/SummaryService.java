package it.musina.summaries;

import it.musina.accounts.AccountModels.AccountView;
import it.musina.accounts.AccountService;
import it.musina.accounts.GroupAccountResolver;
import it.musina.imports.BankOperationType;
import it.musina.imports.ImportModels.DateKind;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class SummaryService {
    public record Slice(BankOperationType type, String label, String amount, int weight) {}

    /** Spicchio per categoria del dizionario; {@code categoryId} nullo solo per i movimenti da categorizzare. */
    public record MerchantSlice(UUID categoryId, String label, String amount, int weight) {}

    public record Summary(
            LocalDate from,
            LocalDate to,
            DateKind dateKind,
            List<DateKind> availableDateKinds,
            List<PeriodScope.AccountCoverage> accounts,
            long movementCount,
            long missingDate,
            String incoming,
            String outgoing,
            String net,
            List<Slice> outgoingSlices,
            List<MerchantSlice> merchantCategorySlices,
            List<MerchantSlice> incomingCategorySlices,
            Transfers transfers) {}

    /**
     * Movimenti con natura trasferimento (Giroconti, Ricariche): esclusi da entrate, uscite e grafici, mostrati a
     * parte. In un gruppo i giroconti fra conti inclusi si compensano nel netto; la variazione di cassa li comprende.
     */
    public record Transfers(String inflow, String outflow, String net, long count) {}

    private record Totals(
            long count,
            BigDecimal incoming,
            BigDecimal outgoing,
            long transferCount,
            BigDecimal transferIn,
            BigDecimal transferOut) {}

    /** Esclusione della natura trasferimento, comune a totali e grafici perché i pesi sommino al totale. */
    private static final String NOT_TRANSFER = " AND NOT EXISTS(SELECT 1 FROM merchant_categories tc"
            + " WHERE tc.family_id=m.family_id AND tc.id=m.merchant_category_id AND tc.nature='TRANSFER')";

    private record Breakdown(List<Slice> operations, List<MerchantSlice> merchants) {}

    private final JdbcClient jdbc;
    private final AccountService accounts;
    private final GroupAccountResolver resolver;
    private final PeriodScope periods;

    public SummaryService(
            JdbcClient jdbc, AccountService accounts, GroupAccountResolver resolver, PeriodScope periods) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.resolver = resolver;
        this.periods = periods;
    }

    public Summary account(UUID family, UUID id, DateKind kind, LocalDate from, LocalDate to) {
        return summarize(family, List.of(accounts.account(family, id)), kind, from, to);
    }

    public Summary group(UUID family, UUID id, DateKind kind, LocalDate from, LocalDate to) {
        return summarize(family, resolver.resolve(family, id), kind, from, to);
    }

    private Summary summarize(
            UUID family, List<AccountView> scope, DateKind requestedKind, LocalDate from, LocalDate to) {
        var period = periods.resolve(family, scope, requestedKind, from, to);
        List<UUID> ids = period.ids();
        from = period.from();
        to = period.to();
        String column = period.column();
        Totals totals = ids.isEmpty()
                ? new Totals(0, BigDecimal.ZERO, BigDecimal.ZERO, 0, BigDecimal.ZERO, BigDecimal.ZERO)
                : jdbc.sql("""
                SELECT count(*) AS total,
                coalesce(sum(CASE WHEN m.amount > 0 AND NOT transfer THEN m.amount ELSE 0 END),0) AS incoming,
                coalesce(sum(CASE WHEN m.amount < 0 AND NOT transfer THEN -m.amount ELSE 0 END),0) AS outgoing,
                count(*) FILTER (WHERE transfer) AS transfer_count,
                coalesce(sum(CASE WHEN m.amount > 0 AND transfer THEN m.amount ELSE 0 END),0) AS transfer_in,
                coalesce(sum(CASE WHEN m.amount < 0 AND transfer THEN -m.amount ELSE 0 END),0) AS transfer_out
                FROM (SELECT m.amount, coalesce(c.nature='TRANSFER',false) AS transfer FROM movements m
                  LEFT JOIN merchant_categories c ON c.family_id=m.family_id AND c.id=m.merchant_category_id
                  WHERE m.family_id=:family AND m.account_id IN (:ids) AND m.""" + column + """
                 BETWEEN :from AND :to) m
                """)
                        .param("family", family)
                        .param("ids", ids)
                        .param("from", from)
                        .param("to", to)
                        .query((rs, index) -> new Totals(
                                rs.getLong("total"),
                                rs.getBigDecimal("incoming"),
                                rs.getBigDecimal("outgoing"),
                                rs.getLong("transfer_count"),
                                rs.getBigDecimal("transfer_in"),
                                rs.getBigDecimal("transfer_out")))
                        .single();
        String outgoing = money(totals.outgoing());
        Breakdown breakdown = totals.outgoing().signum() > 0
                ? operationSlices(family, ids, column, from, to, totals.outgoing())
                : new Breakdown(List.of(), List.of());
        return new Summary(
                from,
                to,
                period.kind(),
                period.available(),
                period.coverage(),
                totals.count(),
                period.missingDate(),
                money(totals.incoming()),
                outgoing,
                money(totals.incoming()
                        .add(totals.transferIn())
                        .subtract(totals.outgoing())
                        .subtract(totals.transferOut())),
                breakdown.operations(),
                breakdown.merchants(),
                totals.incoming().signum() > 0
                        ? categorySlices(family, ids, column, from, to, totals.incoming(), true)
                        : List.of(),
                new Transfers(
                        money(totals.transferIn()),
                        money(totals.transferOut()),
                        money(totals.transferIn().subtract(totals.transferOut())),
                        totals.transferCount()));
    }

    /** Aggregazioni SQL sulla classificazione salvata: stessi criteri dei filtri della lista movimenti. */
    private Breakdown operationSlices(
            UUID family, List<UUID> ids, String column, LocalDate from, LocalDate to, BigDecimal total) {
        String scope = " FROM movements m WHERE m.family_id=:family AND m.account_id IN (:ids) AND m.amount < 0 AND m."
                + column + " BETWEEN :from AND :to" + NOT_TRANSFER;
        var types = jdbc
                .sql("SELECT COALESCE(m.manual_operation_type,m.auto_operation_type,'UNKNOWN') AS type,"
                        + "sum(-m.amount) AS amount" + scope + " GROUP BY 1")
                .param("family", family)
                .param("ids", ids)
                .param("from", from)
                .param("to", to)
                .query((rs, index) ->
                        Map.entry(BankOperationType.valueOf(rs.getString("type")), rs.getBigDecimal("amount")))
                .list()
                .stream()
                .sorted(Map.Entry.comparingByKey())
                .toList();
        int[] weights = Weights.of(types.stream().map(Map.Entry::getValue).toList(), total);
        var slices = new ArrayList<Slice>();
        for (int i = 0; i < types.size(); i++)
            slices.add(new Slice(
                    types.get(i).getKey(),
                    types.get(i).getKey().label(),
                    money(types.get(i).getValue()),
                    weights[i]));
        return new Breakdown(List.copyOf(slices), categorySlices(family, ids, column, from, to, total, false));
    }

    /**
     * Fette per categoria delle uscite ({@code incoming} falso, importi resi positivi) o delle entrate; pesi
     * normalizzati una sola volta sul totale della stessa direzione.
     */
    private List<MerchantSlice> categorySlices(
            UUID family,
            List<UUID> ids,
            String column,
            LocalDate from,
            LocalDate to,
            BigDecimal total,
            boolean incoming) {
        String scope = " FROM movements m WHERE m.family_id=:family AND m.account_id IN (:ids) AND m.amount "
                + (incoming ? ">" : "<") + " 0 AND m." + column + " BETWEEN :from AND :to" + NOT_TRANSFER;
        record CategorySum(UUID id, String label, BigDecimal amount) {}
        var categories = jdbc
                .sql("SELECT m.merchant_category_id AS id,"
                        + "(SELECT c.name FROM merchant_categories c WHERE c.family_id=m.family_id AND c.id=m.merchant_category_id) AS name,"
                        + (incoming ? "sum(m.amount)" : "sum(-m.amount)") + " AS amount" + scope
                        + " GROUP BY m.family_id,m.merchant_category_id")
                .param("family", family)
                .param("ids", ids)
                .param("from", from)
                .param("to", to)
                .query((rs, index) -> new CategorySum(
                        rs.getObject("id", UUID.class),
                        rs.getString("name") == null ? "Da categorizzare" : rs.getString("name"),
                        rs.getBigDecimal("amount")))
                .list()
                .stream()
                .sorted(Comparator.comparing(
                                (CategorySum sum) -> sum.id() == null ? "\uffff" : sum.label(),
                                String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(sum -> sum.id() == null ? "" : sum.id().toString()))
                .toList();
        int[] categoryWeights =
                Weights.of(categories.stream().map(CategorySum::amount).toList(), total);
        var merchants = new ArrayList<MerchantSlice>();
        for (int i = 0; i < categories.size(); i++) {
            var sum = categories.get(i);
            merchants.add(new MerchantSlice(sum.id(), sum.label(), money(sum.amount()), categoryWeights[i]));
        }
        return List.copyOf(merchants);
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }
}
