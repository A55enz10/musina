package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Categorie delle righe di anteprima prima della conferma. */
@Service
@Transactional(readOnly = true)
public class PreviewCategorizationService {
    private final JdbcClient jdbc;
    private final ImporterRegistry registry;
    private final ObjectMapper json;
    private final MerchantResolver merchants;
    private final ClassificationService classification;
    private final FamilyGuard guard;
    private final ImportBatchReader batches;

    public PreviewCategorizationService(
            JdbcClient jdbc,
            ImporterRegistry registry,
            ObjectMapper json,
            MerchantResolver merchants,
            ClassificationService classification,
            FamilyGuard guard,
            ImportBatchReader batches) {
        this.jdbc = jdbc;
        this.registry = registry;
        this.json = json;
        this.merchants = merchants;
        this.classification = classification;
        this.guard = guard;
        this.batches = batches;
    }

    public List<RowCategory> rowCategories(UUID family, UUID batchId) {
        var batch = batches.batch(family, batchId);
        var importer = registry.require(batch.importerId());
        return jdbc
                .sql("""
                SELECT r.source_position,r.payload::text,c.id AS category_id,c.name,r.category_version,r.category_manual
                FROM import_rows r LEFT JOIN merchant_categories c ON c.family_id=r.family_id AND c.id=r.category_id AND NOT c.archived
                WHERE r.family_id=:f AND r.batch_id=:b ORDER BY r.source_position
                """)
                .param("f", family)
                .param("b", batchId)
                .query((rs, index) -> {
                    ParsedRow parsed = json.readValue(rs.getString("payload"), ParsedRow.class);
                    var decision = BankCategoryPolicy.decide(
                            importer.cause(parsed), parsed.description(), null, importer.cardStatement());
                    UUID category = rs.getObject("category_id", UUID.class);
                    boolean manual = rs.getBoolean("category_manual");
                    return new RowCategory(
                            rs.getInt("source_position"),
                            parsed,
                            decision.refinementRequired() ? MerchantResolver.key(parsed.description()) : null,
                            category,
                            rs.getString("name"),
                            rs.getInt("category_version"),
                            !manual || category == null,
                            decision.refinementRequired());
                })
                .list()
                .stream()
                .filter(item -> item.row().status() == RowStatus.VALID)
                .toList();
    }

    /** Esercenti simili nella stessa anteprima; le parole chiave usano invece {@link ClassificationService}. */
    private List<RowCategory> similarRows(UUID family, UUID batchId, int position) {
        if (!batches.batch(family, batchId).status().equals("PREVIEW"))
            throw FamilyGuard.conflict("Importazione già confermata: usa i movimenti del conto.");
        var rows = rowCategories(family, batchId);
        var current = rows.stream()
                .filter(row -> row.position() == position)
                .findFirst()
                .orElseThrow(FamilyGuard::missing);
        var manual = new HashSet<>(jdbc.sql(
                        "SELECT source_position FROM import_rows WHERE family_id=:f AND batch_id=:b AND category_manual")
                .param("f", family)
                .param("b", batchId)
                .query(Integer.class)
                .list());
        return rows.stream()
                .filter(row -> row.position() == position
                        || !manual.contains(row.position())
                                && row.refinementRequired()
                                && MerchantResolver.similar(current.merchant(), row.merchant()))
                .toList();
    }

    public SimilarOccurrences similarRowOccurrences(UUID family, UUID batchId, int position) {
        return similarRowOccurrences(family, batchId, position, null);
    }

    public SimilarOccurrences similarRowOccurrences(UUID family, UUID batchId, int position, String keywords) {
        String words = MerchantKeywords.normalize(keywords);
        if (words == null)
            return new SimilarOccurrences(similarRows(family, batchId, position).size());
        var current = previewRow(family, batchId, position);
        return new SimilarOccurrences(
                classification.keywordOccurrences(family, words, current.row().description(), null, batchId, position));
    }

    private RowCategory previewRow(UUID family, UUID batchId, int position) {
        if (!batches.batch(family, batchId).status().equals("PREVIEW"))
            throw FamilyGuard.conflict("Importazione già confermata: usa i movimenti del conto.");
        return rowCategories(family, batchId).stream()
                .filter(row -> row.position() == position)
                .findFirst()
                .orElseThrow(FamilyGuard::missing);
    }

    @Transactional
    public SimilarOccurrences categorizeSimilarRows(
            UUID family, UUID batchId, int position, UUID actor, BulkCategoryAssignment input) {
        guard.lockFamily(family);
        var batch = batches.batch(family, batchId);
        guard.account(family, batch.accountId(), true);
        String words = MerchantKeywords.normalize(input.keywords());
        if (words != null) {
            var current = previewRow(family, batchId, position);
            int count = classification.keywordOccurrences(
                    family, words, current.row().description(), null, batchId, position);
            if (count == 0 || input.expectedCount() == null || input.expectedCount() != count)
                throw FamilyGuard.conflict("Le occorrenze sono cambiate. Riapri la categorizzazione.");
            categorizeRow(
                    family,
                    batchId,
                    position,
                    actor,
                    new MerchantCategoryAssignment(input.version(), input.categoryId(), false, words));
            return new SimilarOccurrences(count);
        }
        var matches = similarRows(family, batchId, position);
        if (input.expectedCount() == null || input.expectedCount() != matches.size())
            throw FamilyGuard.conflict("Le occorrenze sono cambiate. Riapri la categorizzazione.");
        var current = matches.stream()
                .filter(row -> row.position() == position)
                .findFirst()
                .orElseThrow();
        if (input.categoryId() == null) throw new ImportFailure("Scegli una categoria per le occorrenze simili");
        categorizeRow(
                family,
                batchId,
                position,
                actor,
                new MerchantCategoryAssignment(input.version(), input.categoryId(), false));
        var others = matches.stream()
                .map(RowCategory::position)
                .filter(value -> value != position)
                .toList();
        if (!others.isEmpty())
            jdbc.sql("""
                UPDATE import_rows SET category_id=:c,category_version=category_version+1,category_manual=true,category_updated_by=:u
                WHERE family_id=:f AND batch_id=:b AND source_position IN (:positions) AND NOT category_manual
                """)
                    .param("f", family)
                    .param("b", batchId)
                    .param("positions", others)
                    .param("c", input.categoryId())
                    .param("u", actor)
                    .update();
        merchants.remember(family, actor, current.merchant(), input.categoryId());
        return new SimilarOccurrences(matches.size());
    }

    @Transactional
    public void categorizeRow(UUID family, UUID batchId, int position, UUID actor, MerchantCategoryAssignment input) {
        guard.lockFamily(family);
        var batch = batches.batch(family, batchId);
        guard.account(family, batch.accountId(), true);
        if (!batch.status().equals("PREVIEW"))
            throw FamilyGuard.conflict("Importazione già confermata: modifica la categoria sul movimento.");
        if (input.version() == null || input.version() < 0) throw new ImportFailure("Versione categoria non valida");
        if (input.categoryId() != null
                && !jdbc.sql(
                                "SELECT EXISTS(SELECT 1 FROM merchant_categories WHERE family_id=:f AND id=:c AND NOT archived)")
                        .param("f", family)
                        .param("c", input.categoryId())
                        .query(Boolean.class)
                        .single()) throw FamilyGuard.missing();
        var row = rowCategories(family, batchId).stream()
                .filter(item -> item.position() == position)
                .findFirst()
                .orElseThrow(FamilyGuard::missing);
        int changed = jdbc.sql("""
                UPDATE import_rows SET category_id=:c,category_version=category_version+1,category_manual=true,category_updated_by=:u
                WHERE family_id=:f AND batch_id=:b AND source_position=:p AND category_version=:v
                """)
                .param("f", family)
                .param("b", batchId)
                .param("p", position)
                .param("v", input.version())
                .param("u", actor)
                .param("c", input.categoryId(), java.sql.Types.OTHER)
                .update();
        if (changed == 0) throw FamilyGuard.conflict("Riga modificata: aggiorna l'anteprima.");
        if (input.rememberMerchant() && input.categoryId() != null && row.merchant() != null) {
            merchants.remember(family, actor, row.merchant(), input.categoryId());
            classification.reclassifyPreview(family, batchId, actor);
        }
        classification.applyKeywordRule(
                family, actor, input.keywords(), input.categoryId(), row.row().description());
    }

    @Transactional
    public List<RowCategory> resolvePreview(UUID family, UUID batchId, UUID actor) {
        guard.lockFamily(family);
        var batch = batches.batch(family, batchId);
        guard.account(family, batch.accountId(), true);
        if (!batch.status().equals("PREVIEW"))
            throw FamilyGuard.conflict("Importazione già confermata: lo storico non viene riclassificato.");
        classification.reclassifyPreview(family, batchId, actor);
        return rowCategories(family, batchId);
    }
}
