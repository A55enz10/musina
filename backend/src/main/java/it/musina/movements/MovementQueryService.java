package it.musina.movements;

import static it.musina.imports.ImportModels.*;

import it.musina.imports.BankOperationType;
import it.musina.imports.FamilyGuard;
import it.musina.imports.ImportBatchReader;
import it.musina.imports.ImportFailure;
import it.musina.imports.MerchantResolver;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Consultazione dei movimenti confermati sulla classificazione salvata. */
@Service
@Transactional(readOnly = true)
public class MovementQueryService {
    private final JdbcClient jdbc;
    private final FamilyGuard guard;
    private final ImportBatchReader batches;

    public MovementQueryService(JdbcClient jdbc, FamilyGuard guard, ImportBatchReader batches) {
        this.jdbc = jdbc;
        this.guard = guard;
        this.batches = batches;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountActivityPage activity(UUID family, UUID account, MovementDirection direction, int page, int size) {
        return activity(family, account, direction, page, size, null, null, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountActivityPage activity(
            UUID family,
            UUID account,
            MovementDirection direction,
            int page,
            int size,
            DateKind dateKind,
            LocalDate from,
            LocalDate to) {
        return activity(family, account, direction, page, size, dateKind, from, to, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountActivityPage activity(
            UUID family,
            UUID account,
            MovementDirection direction,
            int page,
            int size,
            DateKind dateKind,
            LocalDate from,
            LocalDate to,
            BankOperationType operationType) {
        return activity(family, account, direction, page, size, dateKind, from, to, operationType, null, false);
    }

    /** Filtri e paginazione in SQL sulla classificazione salvata, gli stessi criteri del riepilogo. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountActivityPage activity(
            UUID family,
            UUID account,
            MovementDirection direction,
            int page,
            int size,
            DateKind dateKind,
            LocalDate from,
            LocalDate to,
            BankOperationType operationType,
            UUID merchantCategoryId,
            boolean uncategorized) {
        guard.account(family, account, false);
        if (merchantCategoryId != null && uncategorized)
            throw new ImportFailure("Scegli una categoria oppure i movimenti da categorizzare");
        if (merchantCategoryId != null) guard.requireCategory(family, merchantCategoryId);
        if (page < 0 || page > 100000 || size < 1 || size > 200 || direction == null)
            throw new ImportFailure("Filtri o pagina non validi");
        if ((from == null) != (to == null)
                || from != null && (dateKind == null || from.isAfter(to) || from.getYear() < 1 || to.getYear() > 9999))
            throw new ImportFailure("Intervallo di date non valido");
        String date = dateKind == null
                ? "COALESCE(m.booking_date,m.operation_date,m.value_date)"
                : switch (dateKind) {
                    case BOOKING -> "m.booking_date";
                    case VALUE -> "m.value_date";
                    case OPERATION -> "m.operation_date";
                };
        String where = " WHERE m.family_id=:f AND m.account_id=:a"
                + switch (direction) {
                    case ALL -> "";
                    case INCOMING -> " AND m.amount > 0";
                    case OUTGOING -> " AND m.amount < 0";
                };
        var params = new HashMap<String, Object>();
        params.put("f", family);
        params.put("a", account);
        if (dateKind != null) where += " AND " + date + " IS NOT NULL";
        if (from != null) {
            where += " AND " + date + " BETWEEN :from AND :to";
            params.put("from", from);
            params.put("to", to);
        }
        if (operationType != null) {
            where += " AND " + EFFECTIVE_TYPE + "=:type";
            params.put("type", operationType.name());
        }
        if (merchantCategoryId != null) {
            where += " AND m.merchant_category_id=:category";
            params.put("category", merchantCategoryId);
        }
        if (uncategorized) where += " AND m.merchant_category_id IS NULL";
        long total = jdbc.sql("SELECT count(*) FROM movements m" + where)
                .params(params)
                .query(Long.class)
                .single();
        params.put("limit", size);
        params.put("offset", (long) page * size);
        var items = jdbc.sql("SELECT m.*," + date + " AS activity_date,category.name AS merchant_category_name"
                        + " FROM movements m LEFT JOIN merchant_categories category"
                        + " ON category.family_id=m.family_id AND category.id=m.merchant_category_id"
                        + where + " ORDER BY " + date + " DESC,m.id LIMIT :limit OFFSET :offset")
                .params(params)
                .query((rs, row) -> {
                    LocalDate booking = rs.getObject("booking_date", LocalDate.class),
                            operation = rs.getObject("operation_date", LocalDate.class);
                    DateKind kind = dateKind != null
                            ? dateKind
                            : booking != null
                                    ? DateKind.BOOKING
                                    : operation != null ? DateKind.OPERATION : DateKind.VALUE;
                    String manual = rs.getString("manual_operation_type");
                    BankOperationType manualType = manual == null ? null : BankOperationType.valueOf(manual);
                    String automatic = rs.getString("auto_operation_type");
                    boolean refinement = rs.getBoolean("refinement_required");
                    UUID category = rs.getObject("merchant_category_id", UUID.class);
                    return new AccountActivityItem(
                            rs.getObject("id", UUID.class),
                            rs.getObject("activity_date", LocalDate.class),
                            kind,
                            rs.getBigDecimal("amount").toPlainString(),
                            rs.getString("currency"),
                            rs.getString("source_cause"),
                            rs.getString("description"),
                            manualType != null
                                    ? manualType
                                    : automatic == null
                                            ? BankOperationType.UNKNOWN
                                            : BankOperationType.valueOf(automatic),
                            manualType != null ? OperationTypeSource.MANUAL : OperationTypeSource.AUTOMATIC,
                            rs.getInt("operation_type_version"),
                            manualType,
                            category,
                            rs.getString("merchant_category_name"),
                            rs.getInt("merchant_category_version"),
                            rs.getString("source_merchant_category"),
                            refinement ? MerchantResolver.key(rs.getString("description")) : null,
                            category != null && rs.getBoolean("category_automatic"),
                            refinement);
                })
                .list();
        return new AccountActivityPage(items, total, page, size);
    }

    /** Tipo bancario effettivo: scelta manuale, altrimenti riconoscimento salvato. */
    private static final String EFFECTIVE_TYPE = "COALESCE(m.manual_operation_type,m.auto_operation_type,'UNKNOWN')";

    public MovementPage movements(
            UUID family, UUID account, DateKind kind, LocalDate from, LocalDate to, UUID importId, int page, int size) {
        guard.account(family, account, false);
        if (page < 0 || page > 100000 || size < 1 || size > 200 || (from != null && to != null && from.isAfter(to)))
            throw new ImportFailure("Filtri o pagina non validi");
        if (importId != null && !batches.batch(family, importId).accountId().equals(account))
            throw FamilyGuard.missing();
        String date = switch (kind) {
            case BOOKING -> "m.booking_date";
            case VALUE -> "m.value_date";
            case OPERATION -> "m.operation_date";
        };
        String base = " FROM movements m WHERE m.family_id=:f AND m.account_id=:a";
        var params = new HashMap<String, Object>();
        params.put("f", family);
        params.put("a", account);
        if (importId != null) {
            base +=
                    " AND EXISTS(SELECT 1 FROM movement_sources s JOIN import_rows r ON r.id=s.source_row_id AND r.family_id=s.family_id WHERE s.family_id=m.family_id AND s.movement_id=m.id AND r.batch_id=:batch)";
            params.put("batch", importId);
        }
        long missing = jdbc.sql("SELECT count(*)" + base + " AND " + date + " IS NULL")
                .params(params)
                .query(Long.class)
                .single();
        String filtered = base + " AND " + date + " IS NOT NULL";
        if (from != null) {
            filtered += " AND " + date + ">=:from";
            params.put("from", from);
        }
        if (to != null) {
            filtered += " AND " + date + "<=:to";
            params.put("to", to);
        }
        long total = jdbc.sql("SELECT count(*)" + filtered)
                .params(params)
                .query(Long.class)
                .single();
        var items = jdbc.sql("""
                SELECT m.*,(SELECT c.name FROM merchant_categories c WHERE c.family_id=m.family_id AND c.id=m.merchant_category_id) AS category_name,
                (SELECT r.batch_id FROM movement_sources s JOIN import_rows r ON r.id=s.source_row_id AND r.family_id=s.family_id
                 WHERE s.family_id=m.family_id AND s.movement_id=m.id ORDER BY r.batch_id LIMIT 1) AS import_id
                """ + filtered + " ORDER BY " + date + " DESC,m.id LIMIT :limit OFFSET :offset")
                .params(params)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query((rs, row) -> new MovementView(
                        rs.getObject("id", UUID.class),
                        rs.getObject("booking_date", LocalDate.class),
                        rs.getObject("value_date", LocalDate.class),
                        rs.getObject("operation_date", LocalDate.class),
                        rs.getString("description"),
                        rs.getBigDecimal("amount").toPlainString(),
                        rs.getString("currency"),
                        rs.getString("category_name") == null ? "Da categorizzare" : rs.getString("category_name"),
                        rs.getObject("import_id", UUID.class)))
                .list();
        return new MovementPage(items, total, missing, page, size);
    }
}
