package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * Applica la classificazione automatica a movimenti e anteprime. Le scelte manuali non vengono mai modificate; le
 * categorie automatiche si ricalcolano con le regole correnti. Chiamato dentro la transazione del chiamante, che deve
 * già detenere il lock della famiglia.
 */
@Service
public class ClassificationService {
    private final JdbcClient jdbc;
    private final ImporterRegistry registry;
    private final ObjectMapper json;
    private final MerchantResolver merchants;

    public ClassificationService(
            JdbcClient jdbc, ImporterRegistry registry, ObjectMapper json, MerchantResolver merchants) {
        this.jdbc = jdbc;
        this.registry = registry;
        this.json = json;
        this.merchants = merchants;
    }

    /** Movimenti e anteprime aperte dell'intera famiglia, dopo una modifica delle regole. */
    public void reclassifyFamily(UUID family, UUID actor) {
        var session = merchants.forFamily(family);
        reclassifyMovements(family, actor, null, session);
        reclassifyPreviews(family, actor, null, session);
    }

    public void reclassifyMovement(UUID family, UUID movement, UUID actor) {
        reclassifyMovements(family, actor, movement, merchants.forFamily(family));
    }

    public void reclassifyPreview(UUID family, UUID batch, UUID actor) {
        reclassifyPreviews(family, actor, batch, merchants.forFamily(family));
    }

    private record StoredMovement(
            UUID id,
            String description,
            String cause,
            boolean cardStatement,
            BankOperationType manualType,
            UUID category,
            boolean categoryAutomatic,
            String autoType,
            boolean refinementRequired,
            Integer version,
            UUID author) {}

    private void reclassifyMovements(UUID family, UUID actor, UUID only, MerchantResolver.Session session) {
        var movements = jdbc.sql("""
                SELECT m.id,m.description,m.source_cause,m.card_statement,m.manual_operation_type,m.merchant_category_id,
                    m.category_automatic,m.auto_operation_type,m.refinement_required,m.classification_version,
                    coalesce(m.merchant_category_updated_by,source.created_by) AS author
                FROM movements m LEFT JOIN LATERAL (
                    SELECT b.created_by FROM movement_sources s
                    JOIN import_rows r ON r.family_id=s.family_id AND r.account_id=s.account_id AND r.id=s.source_row_id
                    JOIN import_batches b ON b.family_id=r.family_id AND b.account_id=r.account_id AND b.id=r.batch_id
                    WHERE s.family_id=m.family_id AND s.account_id=m.account_id AND s.movement_id=m.id
                    ORDER BY r.batch_id,r.source_position LIMIT 1
                ) source ON true
                WHERE m.family_id=:f AND (CAST(:only AS uuid) IS NULL OR m.id=:only)
                """)
                .param("f", family)
                .param("only", only, java.sql.Types.OTHER)
                .query((rs, row) -> {
                    String manual = rs.getString("manual_operation_type");
                    return new StoredMovement(
                            rs.getObject("id", UUID.class),
                            rs.getString("description"),
                            rs.getString("source_cause"),
                            rs.getBoolean("card_statement"),
                            manual == null ? null : BankOperationType.valueOf(manual),
                            rs.getObject("merchant_category_id", UUID.class),
                            rs.getBoolean("category_automatic"),
                            rs.getString("auto_operation_type"),
                            rs.getBoolean("refinement_required"),
                            rs.getObject("classification_version", Integer.class),
                            rs.getObject("author", UUID.class));
                })
                .list();
        for (var movement : movements) {
            var decision = BankCategoryPolicy.decide(
                    movement.cause(), movement.description(), movement.manualType(), movement.cardStatement());
            boolean manual = movement.category() != null && !movement.categoryAutomatic();
            UUID target = manual ? movement.category() : session.categorize(decision, movement.description());
            UUID author = actor != null ? actor : movement.author();
            // Senza autore attribuibile (movimento privo di sorgente) la categoria resta invariata.
            boolean categoryChanged = !manual
                    && author != null
                    && (!Objects.equals(target, movement.category())
                            || movement.categoryAutomatic() != (target != null));
            boolean decisionChanged = !decision.automaticType().name().equals(movement.autoType())
                    || decision.refinementRequired() != movement.refinementRequired()
                    || !Objects.equals(movement.version(), BankCategoryPolicy.VERSION);
            if (!categoryChanged && !decisionChanged) continue;
            jdbc.sql("""
                    UPDATE movements SET auto_operation_type=:type,refinement_required=:refinement,classification_version=:policy,
                        merchant_category_id=CASE WHEN :touch THEN CAST(:category AS uuid) ELSE merchant_category_id END,
                        category_automatic=CASE WHEN :touch THEN :automatic ELSE category_automatic END,
                        merchant_category_version=CASE WHEN :touch THEN merchant_category_version+1 ELSE merchant_category_version END,
                        merchant_category_updated_at=CASE WHEN :touch THEN CURRENT_TIMESTAMP ELSE merchant_category_updated_at END,
                        merchant_category_updated_by=CASE WHEN :touch THEN CAST(:author AS uuid) ELSE merchant_category_updated_by END
                    WHERE family_id=:f AND id=:id
                    """)
                    .param("type", decision.automaticType().name())
                    .param("refinement", decision.refinementRequired())
                    .param("policy", BankCategoryPolicy.VERSION)
                    .param("touch", categoryChanged)
                    .param("category", target, java.sql.Types.OTHER)
                    .param("automatic", target != null)
                    .param("author", author, java.sql.Types.OTHER)
                    .param("f", family)
                    .param("id", movement.id())
                    .update();
        }
    }

    private void reclassifyPreviews(UUID family, UUID actor, UUID only, MerchantResolver.Session session) {
        record Row(
                UUID batch, int position, ParsedRow parsed, String importer, UUID category, String key, UUID author) {}
        var rows = jdbc.sql("""
                SELECT r.batch_id,r.source_position,r.payload::text,r.category_id,r.merchant_key,b.importer_id,b.created_by
                FROM import_rows r JOIN import_batches b ON b.family_id=r.family_id AND b.id=r.batch_id
                WHERE r.family_id=:f AND b.status='PREVIEW' AND NOT r.category_manual
                    AND (CAST(:only AS uuid) IS NULL OR r.batch_id=:only)
                """)
                .param("f", family)
                .param("only", only, java.sql.Types.OTHER)
                .query((rs, index) -> new Row(
                        rs.getObject("batch_id", UUID.class),
                        rs.getInt("source_position"),
                        json.readValue(rs.getString("payload"), ParsedRow.class),
                        rs.getString("importer_id"),
                        rs.getObject("category_id", UUID.class),
                        rs.getString("merchant_key"),
                        rs.getObject("created_by", UUID.class)))
                .list();
        for (var row : rows) {
            if (row.parsed().status() != RowStatus.VALID) continue;
            var importer = registry.require(row.importer());
            var decision = BankCategoryPolicy.decide(
                    importer.cause(row.parsed()), row.parsed().description(), null, importer.cardStatement());
            String key = decision.refinementRequired()
                    ? MerchantResolver.key(row.parsed().description())
                    : null;
            UUID category = session.categorize(decision, row.parsed().description());
            if (Objects.equals(category, row.category()) && Objects.equals(key, row.key())) continue;
            jdbc.sql("""
                    UPDATE import_rows SET category_id=:c,merchant_key=:key,category_version=category_version+1,category_updated_by=:u
                    WHERE family_id=:f AND batch_id=:b AND source_position=:p AND NOT category_manual
                    """)
                    .param("c", category, java.sql.Types.OTHER)
                    .param("key", key, java.sql.Types.VARCHAR)
                    .param("u", actor != null ? actor : row.author())
                    .param("f", family)
                    .param("b", row.batch())
                    .param("p", row.position())
                    .update();
        }
    }

    /** Copia una volta i fatti della riga sorgente sui movimenti non ancora classificati (dati precedenti a V12). */
    public int completeSources(UUID family) {
        record Source(UUID movement, String payload, String importer) {}
        var pending = jdbc.sql("""
                SELECT m.id,source.payload,source.importer_id FROM movements m LEFT JOIN LATERAL (
                    SELECT r.payload::text AS payload,b.importer_id FROM movement_sources s
                    JOIN import_rows r ON r.family_id=s.family_id AND r.account_id=s.account_id AND r.id=s.source_row_id
                    JOIN import_batches b ON b.family_id=r.family_id AND b.account_id=r.account_id AND b.id=r.batch_id
                    WHERE s.family_id=m.family_id AND s.account_id=m.account_id AND s.movement_id=m.id
                    ORDER BY r.batch_id,r.source_position,r.id LIMIT 1
                ) source ON true
                WHERE m.family_id=:f AND m.classification_version IS NULL
                """)
                .param("f", family)
                .query((rs, row) -> new Source(
                        rs.getObject("id", UUID.class), rs.getString("payload"), rs.getString("importer_id")))
                .list();
        for (var source : pending) {
            String cause = null, merchantCategory = null;
            boolean card = false;
            if (source.payload() != null) {
                var importer = registry.require(source.importer());
                var parsed = json.readValue(source.payload(), ParsedRow.class);
                cause = importer.cause(parsed);
                merchantCategory = importer.merchantCategory(parsed);
                card = importer.cardStatement();
            }
            jdbc.sql("""
                    UPDATE movements SET source_cause=:cause,source_merchant_category=:merchant,card_statement=:card
                    WHERE family_id=:f AND id=:id
                    """)
                    .param("cause", cause, java.sql.Types.VARCHAR)
                    .param("merchant", merchantCategory, java.sql.Types.VARCHAR)
                    .param("card", card)
                    .param("f", family)
                    .param("id", source.movement())
                    .update();
        }
        return pending.size();
    }

    /**
     * Voci della famiglia che riceveranno la categoria di una regola a parole chiave: movimenti e righe di anteprima
     * non manuali, più la voce corrente. Zero se la voce corrente non contiene tutte le parole.
     */
    public int keywordOccurrences(
            UUID family,
            String words,
            String currentDescription,
            UUID currentMovement,
            UUID currentBatch,
            Integer currentPosition) {
        if (words == null || !MerchantKeywords.matches(currentDescription, words)) return 0;
        var movements = jdbc.sql("""
                SELECT id,description FROM movements WHERE family_id=:f AND (merchant_category_id IS NULL OR category_automatic)
                """)
                .param("f", family)
                .query((rs, row) -> new String[] {rs.getString("id"), rs.getString("description")})
                .list();
        var matched = new HashSet<String>();
        for (var movement : movements)
            if (MerchantKeywords.matches(movement[1], words)) matched.add("m:" + movement[0]);
        List<String[]> rows = jdbc.sql("""
                SELECT r.batch_id,r.source_position,r.payload::text FROM import_rows r
                JOIN import_batches b ON b.family_id=r.family_id AND b.id=r.batch_id
                WHERE r.family_id=:f AND b.status='PREVIEW' AND NOT r.category_manual
                """)
                .param("f", family)
                .query((rs, row) -> new String[] {
                    rs.getString("batch_id") + "/" + rs.getInt("source_position"), rs.getString("payload")
                })
                .list();
        for (var row : rows) {
            var parsed = json.readValue(row[1], ParsedRow.class);
            if (parsed.status() == RowStatus.VALID && MerchantKeywords.matches(parsed.description(), words))
                matched.add("r:" + row[0]);
        }
        if (currentMovement != null) matched.add("m:" + currentMovement);
        if (currentBatch != null) matched.add("r:" + currentBatch + "/" + currentPosition);
        return matched.size();
    }

    /** Parole chiave compilate: la scelta diventa una regola applicata subito alle voci non manuali della famiglia. */
    public void applyKeywordRule(UUID family, UUID actor, String keywords, UUID category, String description) {
        String words = MerchantKeywords.normalize(keywords);
        if (words == null) return;
        if (category == null) throw new ImportFailure("Scegli una categoria per la regola a parole chiave");
        if (!MerchantKeywords.matches(description, words))
            throw FamilyGuard.conflict("Le parole chiave devono comparire tutte nella voce corrente.");
        merchants.rememberKeywords(family, actor, words, category);
        reclassifyFamily(family, actor);
    }
}
