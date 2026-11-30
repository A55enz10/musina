package it.musina.reports;

import it.musina.accounts.AccountModels.AccountView;
import it.musina.accounts.AccountService;
import it.musina.accounts.GroupAccountResolver;
import it.musina.imports.CategoryNature;
import it.musina.imports.FamilyGuard;
import it.musina.imports.ImportFailure;
import it.musina.imports.ImportModels.DateKind;
import it.musina.summaries.PeriodScope;
import it.musina.summaries.Weights;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Report economico per conto o gruppo (ADR 0023, formule di DOMAIN.md). Partizioni per natura della categoria: redditi
 * R, consumi C, altre uscite O, altre entrate A, trasferimenti T, da chiarire N. Entrate I = R + A, uscite U = C + O,
 * differenza D = I - U; identità di controllo Δ = D + T + N. Importi esatti in NUMERIC/BigDecimal, mai virgola mobile.
 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ReportService {
    /** Flussi separati dai totali: entrate, uscite e netto con segno, numero di movimenti. */
    public record Flow(String inflow, String outflow, String net, long count) {}

    /**
     * Riga per categoria orientata come la sua sezione: entrate positive per R/A, spese positive per C/O (un rimborso
     * netto rende negativo l'importo, senza valore assoluto). {@code weight} solo per le spese positive del grafico.
     */
    public record CategoryLine(
            UUID categoryId,
            String label,
            CategoryNature nature,
            String amount,
            String previous,
            int weight,
            long count) {}

    /** Mese dell'andamento; {@code movements} zero distingue un mese senza dati da un mese a saldo zero. */
    public record MonthPoint(String month, String income, String expenses, String difference, long movements) {}

    public record Report(
            LocalDate from,
            LocalDate to,
            DateKind dateKind,
            List<DateKind> availableDateKinds,
            List<PeriodScope.AccountCoverage> accounts,
            long movementCount,
            long missingDate,
            String income,
            String earnings,
            String otherIncome,
            String expenses,
            String consumption,
            String otherOutflow,
            String difference,
            String cashIn,
            String cashOut,
            String cashNet,
            Flow transfers,
            Flow unclear,
            boolean balanced,
            List<CategoryLine> incomeLines,
            List<CategoryLine> consumptionLines,
            List<CategoryLine> otherOutflowLines,
            List<CategoryLine> expenseLines,
            LocalDate previousFrom,
            LocalDate previousTo,
            String previousConsumption,
            String previousIncome,
            String previousExpenses,
            List<MonthPoint> trend) {}

    public record ReportMovement(
            UUID id,
            UUID accountId,
            String accountName,
            LocalDate date,
            String description,
            String amount,
            String currency,
            UUID categoryId,
            String categoryName,
            CategoryNature nature) {}

    public record ReportMovementPage(List<ReportMovement> items, long total, int page, int size) {}

    private record Group(
            CategoryNature nature, UUID id, String name, long count, BigDecimal net, BigDecimal in, BigDecimal out) {}

    private static final String UNCATEGORIZED = "Da categorizzare";
    private static final String NATURE = "COALESCE(c.nature,'UNCLEAR')";

    private final JdbcClient jdbc;
    private final AccountService accounts;
    private final GroupAccountResolver resolver;
    private final PeriodScope periods;
    private final FamilyGuard guard;

    public ReportService(
            JdbcClient jdbc,
            AccountService accounts,
            GroupAccountResolver resolver,
            PeriodScope periods,
            FamilyGuard guard) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.resolver = resolver;
        this.periods = periods;
        this.guard = guard;
    }

    /** Perimetro verificato sulla famiglia: 404 per conti o gruppi di altre famiglie. */
    public List<AccountView> scope(UUID family, String type, UUID id) {
        return switch (type) {
            case "accounts" -> List.of(accounts.account(family, id));
            case "groups" -> resolver.resolve(family, id);
            default -> throw FamilyGuard.missing();
        };
    }

    public Report report(UUID family, String type, UUID id, DateKind kind, LocalDate from, LocalDate to) {
        var period = periods.resolve(family, scope(family, type, id), kind, from, to);
        var groups = groups(family, period.ids(), period.column(), period.from(), period.to());
        LocalDate[] previous = previousPeriod(period.from(), period.to());
        var previousGroups = groups(family, period.ids(), period.column(), previous[0], previous[1]);
        BigDecimal r = net(groups, CategoryNature.INCOME), a = net(groups, CategoryNature.OTHER_INFLOW);
        BigDecimal c = net(groups, CategoryNature.CONSUMPTION).negate(),
                o = net(groups, CategoryNature.OTHER_OUTFLOW).negate();
        BigDecimal t = net(groups, CategoryNature.TRANSFER), n = net(groups, CategoryNature.UNCLEAR);
        BigDecimal income = r.add(a), expenses = c.add(o), difference = income.subtract(expenses);
        BigDecimal cashIn = groups.stream().map(Group::in).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cashOut = groups.stream().map(Group::out).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cashNet = cashIn.subtract(cashOut);
        return new Report(
                period.from(),
                period.to(),
                period.kind(),
                period.available(),
                period.coverage(),
                groups.stream().mapToLong(Group::count).sum(),
                period.missingDate(),
                money(income),
                money(r),
                money(a),
                money(expenses),
                money(c),
                money(o),
                money(difference),
                money(cashIn),
                money(cashOut),
                money(cashNet),
                flow(groups, CategoryNature.TRANSFER),
                flow(groups, CategoryNature.UNCLEAR),
                cashNet.compareTo(difference.add(t).add(n)) == 0,
                lines(groups, previousGroups, false, CategoryNature.INCOME, CategoryNature.OTHER_INFLOW),
                lines(groups, previousGroups, true, CategoryNature.CONSUMPTION),
                lines(groups, previousGroups, true, CategoryNature.OTHER_OUTFLOW),
                lines(groups, previousGroups, true, CategoryNature.CONSUMPTION, CategoryNature.OTHER_OUTFLOW),
                previous[0],
                previous[1],
                money(net(previousGroups, CategoryNature.CONSUMPTION).negate()),
                money(net(previousGroups, CategoryNature.INCOME).add(net(previousGroups, CategoryNature.OTHER_INFLOW))),
                money(net(previousGroups, CategoryNature.CONSUMPTION)
                        .add(net(previousGroups, CategoryNature.OTHER_OUTFLOW))
                        .negate()),
                trend(family, period.ids(), period.column(), period.to()));
    }

    public ReportMovementPage movements(
            UUID family,
            String type,
            UUID id,
            DateKind kind,
            LocalDate from,
            LocalDate to,
            CategoryNature nature,
            UUID categoryId,
            boolean uncategorized,
            int page,
            int size) {
        if (page < 0 || page > 100000 || size < 1 || size > 200) throw new ImportFailure("Pagina non valida");
        if (categoryId != null && uncategorized)
            throw new ImportFailure("Scegli una categoria oppure i movimenti da categorizzare");
        if (categoryId != null) guard.requireCategory(family, categoryId);
        var period = periods.resolve(family, scope(family, type, id), kind, from, to);
        if (period.ids().isEmpty()) return new ReportMovementPage(List.of(), 0, page, size);
        String where = " FROM movements m JOIN accounts a ON a.family_id=m.family_id AND a.id=m.account_id"
                + " LEFT JOIN merchant_categories c ON c.family_id=m.family_id AND c.id=m.merchant_category_id"
                + " WHERE m.family_id=:f AND m.account_id IN (:ids) AND m." + period.column()
                + " BETWEEN :from AND :to";
        var params = new HashMap<String, Object>();
        params.put("f", family);
        params.put("ids", period.ids());
        params.put("from", period.from());
        params.put("to", period.to());
        if (nature != null) {
            where += " AND " + NATURE + "=:nature";
            params.put("nature", nature.name());
        }
        if (categoryId != null) {
            where += " AND m.merchant_category_id=:category";
            params.put("category", categoryId);
        }
        if (uncategorized) where += " AND m.merchant_category_id IS NULL";
        long total = jdbc.sql("SELECT count(*)" + where)
                .params(params)
                .query(Long.class)
                .single();
        params.put("limit", size);
        params.put("offset", (long) page * size);
        var items = jdbc.sql("SELECT m.id,m.account_id,a.name AS account_name,m." + period.column()
                        + " AS movement_date,m.description,m.amount,m.currency,m.merchant_category_id,c.name AS category_name,"
                        + NATURE + " AS nature" + where
                        + " ORDER BY movement_date DESC,m.id LIMIT :limit OFFSET :offset")
                .params(params)
                .query((rs, row) -> new ReportMovement(
                        rs.getObject("id", UUID.class),
                        rs.getObject("account_id", UUID.class),
                        rs.getString("account_name"),
                        rs.getObject("movement_date", LocalDate.class),
                        rs.getString("description"),
                        rs.getBigDecimal("amount").toPlainString(),
                        rs.getString("currency"),
                        rs.getObject("merchant_category_id", UUID.class),
                        rs.getString("category_name"),
                        CategoryNature.valueOf(rs.getString("nature"))))
                .list();
        return new ReportMovementPage(items, total, page, size);
    }

    private List<Group> groups(UUID family, List<UUID> ids, String column, LocalDate from, LocalDate to) {
        if (ids.isEmpty()) return List.of();
        return jdbc.sql("SELECT " + NATURE + " AS nature,m.merchant_category_id AS id,c.name,count(*) AS n,"
                        + "sum(m.amount) AS net,coalesce(sum(CASE WHEN m.amount>0 THEN m.amount END),0) AS inflow,"
                        + "coalesce(sum(CASE WHEN m.amount<0 THEN -m.amount END),0) AS outflow"
                        + " FROM movements m LEFT JOIN merchant_categories c"
                        + " ON c.family_id=m.family_id AND c.id=m.merchant_category_id"
                        + " WHERE m.family_id=:f AND m.account_id IN (:ids) AND m." + column
                        + " BETWEEN :from AND :to GROUP BY 1,2,3")
                .param("f", family)
                .param("ids", ids)
                .param("from", from)
                .param("to", to)
                .query((rs, row) -> new Group(
                        CategoryNature.valueOf(rs.getString("nature")),
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getLong("n"),
                        rs.getBigDecimal("net"),
                        rs.getBigDecimal("inflow"),
                        rs.getBigDecimal("outflow")))
                .list();
    }

    private static BigDecimal net(List<Group> groups, CategoryNature nature) {
        return groups.stream()
                .filter(group -> group.nature() == nature)
                .map(Group::net)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Flow flow(List<Group> groups, CategoryNature nature) {
        var matching = groups.stream().filter(group -> group.nature() == nature).toList();
        BigDecimal in = matching.stream().map(Group::in).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal out = matching.stream().map(Group::out).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Flow(
                money(in),
                money(out),
                money(in.subtract(out)),
                matching.stream().mapToLong(Group::count).sum());
    }

    /** Righe per categoria della sezione, ordinate per importo; i pesi coprono solo le spese nette positive. */
    private static List<CategoryLine> lines(
            List<Group> groups, List<Group> previous, boolean spending, CategoryNature... natures) {
        var set = EnumSet.copyOf(Arrays.asList(natures));
        var current =
                groups.stream().filter(group -> set.contains(group.nature())).toList();
        var amounts = current.stream()
                .map(group -> spending ? group.net().negate() : group.net())
                .toList();
        var positive = amounts.stream().filter(amount -> amount.signum() > 0).toList();
        BigDecimal total = positive.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        int[] weights = total.signum() > 0 ? Weights.of(positive, total) : new int[0];
        var result = new ArrayList<CategoryLine>();
        int weightIndex = 0;
        for (int i = 0; i < current.size(); i++) {
            var group = current.get(i);
            BigDecimal amount = amounts.get(i);
            BigDecimal before = previous.stream()
                    .filter(item -> item.nature() == group.nature() && Objects.equals(item.id(), group.id()))
                    .map(item -> spending ? item.net().negate() : item.net())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            result.add(new CategoryLine(
                    group.id(),
                    group.name() == null ? UNCATEGORIZED : group.name(),
                    group.nature(),
                    money(amount),
                    money(before),
                    amount.signum() > 0 ? weights[weightIndex++] : 0,
                    group.count()));
        }
        result.sort(Comparator.comparing((CategoryLine line) -> new BigDecimal(line.amount()))
                .reversed()
                .thenComparing(CategoryLine::label, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(result);
    }

    /** Periodo precedente di pari durata: stessi mesi interi se il periodo è fatto di mesi interi. */
    static LocalDate[] previousPeriod(LocalDate from, LocalDate to) {
        boolean wholeMonths =
                from.getDayOfMonth() == 1 && to.equals(YearMonth.from(to).atEndOfMonth());
        if (wholeMonths) {
            long months = ChronoUnit.MONTHS.between(YearMonth.from(from), YearMonth.from(to)) + 1;
            YearMonth start = YearMonth.from(from).minusMonths(months);
            return new LocalDate[] {start.atDay(1), from.minusDays(1)};
        }
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return new LocalDate[] {from.minusDays(days), from.minusDays(1)};
    }

    /** Ultimi dodici mesi fino al mese di fine periodo, con la stessa data di riferimento. */
    private List<MonthPoint> trend(UUID family, List<UUID> ids, String column, LocalDate to) {
        YearMonth last = YearMonth.from(to), first = last.minusMonths(11);
        record Cell(String month, CategoryNature nature, BigDecimal net, long count) {}
        var cells = ids.isEmpty()
                ? List.<Cell>of()
                : jdbc.sql("SELECT to_char(m." + column + ",'YYYY-MM') AS month," + NATURE
                                + " AS nature,sum(m.amount) AS net,count(*) AS n FROM movements m"
                                + " LEFT JOIN merchant_categories c ON c.family_id=m.family_id AND c.id=m.merchant_category_id"
                                + " WHERE m.family_id=:f AND m.account_id IN (:ids) AND m." + column
                                + " BETWEEN :from AND :to GROUP BY 1,2")
                        .param("f", family)
                        .param("ids", ids)
                        .param("from", first.atDay(1))
                        .param("to", last.atEndOfMonth())
                        .query((rs, row) -> new Cell(
                                rs.getString("month"),
                                CategoryNature.valueOf(rs.getString("nature")),
                                rs.getBigDecimal("net"),
                                rs.getLong("n")))
                        .list();
        var points = new ArrayList<MonthPoint>();
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            String key = month.toString();
            var monthCells =
                    cells.stream().filter(cell -> cell.month().equals(key)).toList();
            BigDecimal income = monthCells.stream()
                    .filter(cell ->
                            cell.nature() == CategoryNature.INCOME || cell.nature() == CategoryNature.OTHER_INFLOW)
                    .map(Cell::net)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal expenses = monthCells.stream()
                    .filter(cell -> cell.nature() == CategoryNature.CONSUMPTION
                            || cell.nature() == CategoryNature.OTHER_OUTFLOW)
                    .map(Cell::net)
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .negate();
            points.add(new MonthPoint(
                    key,
                    money(income),
                    money(expenses),
                    money(income.subtract(expenses)),
                    monthCells.stream().mapToLong(Cell::count).sum()));
        }
        return List.copyOf(points);
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }
}
