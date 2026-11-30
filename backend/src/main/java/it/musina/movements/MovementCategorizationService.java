package it.musina.movements;

import static it.musina.imports.ImportModels.*;

import it.musina.imports.ClassificationService;
import it.musina.imports.FamilyGuard;
import it.musina.imports.ImportFailure;
import it.musina.imports.MerchantKeywords;
import it.musina.imports.MerchantResolver;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tipo bancario e categoria dei movimenti confermati, singoli o per occorrenze simili. */
@Service
@Transactional(readOnly = true)
public class MovementCategorizationService {
    private final JdbcClient jdbc;
    private final MerchantResolver merchants;
    private final ClassificationService classification;
    private final FamilyGuard guard;
    private final MovementQueryService queries;

    public MovementCategorizationService(
            JdbcClient jdbc,
            MerchantResolver merchants,
            ClassificationService classification,
            FamilyGuard guard,
            MovementQueryService queries) {
        this.jdbc = jdbc;
        this.merchants = merchants;
        this.classification = classification;
        this.guard = guard;
        this.queries = queries;
    }

    @Transactional
    public void classify(UUID family, UUID account, UUID movement, UUID actor, OperationTypeInput input) {
        if (input == null || input.version() == null || input.version() < 0 || !input.isChoiceValid())
            throw new ImportFailure("Scegli un tipo oppure il riconoscimento automatico con una versione valida");
        // Anche i conti archiviati restano classificabili; lock famiglia poi conto, come negli altri comandi.
        guard.lockFamily(family);
        jdbc.sql("SELECT id FROM accounts WHERE family_id=:f AND id=:a FOR UPDATE")
                .param("f", family)
                .param("a", account)
                .query(UUID.class)
                .optional()
                .orElseThrow(FamilyGuard::missing);
        int changed = jdbc.sql("""
                UPDATE movements SET manual_operation_type=:type, operation_type_version=operation_type_version+1,
                    operation_type_updated_at=CURRENT_TIMESTAMP, operation_type_updated_by=:actor
                WHERE family_id=:f AND account_id=:a AND id=:id AND operation_type_version=:version
                """)
                .param("f", family)
                .param("a", account)
                .param("id", movement)
                .param("actor", actor)
                .param("version", input.version())
                .param("type", input.automatic() ? null : input.operationType().name(), java.sql.Types.VARCHAR)
                .update();
        if (changed == 0) {
            boolean exists = jdbc.sql(
                            "SELECT EXISTS(SELECT 1 FROM movements WHERE family_id=:f AND account_id=:a AND id=:id)")
                    .param("f", family)
                    .param("a", account)
                    .param("id", movement)
                    .query(Boolean.class)
                    .single();
            if (!exists) throw FamilyGuard.missing();
            throw FamilyGuard.conflict(
                    "Il movimento è stato modificato. Aggiorna i movimenti e riapri la classificazione.");
        }
        // Il tipo cambia l'obbligo di scelta e la categoria di sistema; le categorie manuali restano.
        classification.reclassifyMovement(family, movement, actor);
    }

    @Transactional
    public void categorize(UUID family, UUID account, UUID movement, UUID actor, MerchantCategoryAssignment input) {
        if (input == null || input.version() == null || input.version() < 0)
            throw new ImportFailure("Versione categoria non valida");
        jdbc.sql("SELECT id FROM families WHERE id=:f FOR UPDATE")
                .param("f", family)
                .query(UUID.class)
                .single();
        jdbc.sql("SELECT id FROM accounts WHERE family_id=:f AND id=:a FOR UPDATE")
                .param("f", family)
                .param("a", account)
                .query(UUID.class)
                .optional()
                .orElseThrow(FamilyGuard::missing);
        String description = jdbc.sql(
                        "SELECT description FROM movements WHERE family_id=:f AND account_id=:a AND id=:id")
                .param("f", family)
                .param("a", account)
                .param("id", movement)
                .query(String.class)
                .optional()
                .orElseThrow(FamilyGuard::missing);
        if (input.categoryId() != null) {
            guard.requireCategory(family, input.categoryId());
            boolean selectable = jdbc.sql("""
                    SELECT NOT c.archived OR EXISTS(SELECT 1 FROM movements m WHERE m.family_id=:f AND m.account_id=:a AND m.id=:movement AND m.merchant_category_id=c.id)
                    FROM merchant_categories c WHERE c.family_id=:f AND c.id=:category
                    """)
                    .param("f", family)
                    .param("a", account)
                    .param("movement", movement)
                    .param("category", input.categoryId())
                    .query(Boolean.class)
                    .single();
            if (!selectable)
                throw FamilyGuard.conflict("Categoria rimossa dal dizionario: scegli una categoria disponibile.");
        }
        int changed = jdbc.sql("""
                UPDATE movements SET merchant_category_id=:category,merchant_category_version=merchant_category_version+1,
                    merchant_category_updated_at=CURRENT_TIMESTAMP,merchant_category_updated_by=:actor,category_automatic=false
                WHERE family_id=:f AND account_id=:a AND id=:id AND merchant_category_version=:version
                """)
                .param("f", family)
                .param("a", account)
                .param("id", movement)
                .param("actor", actor)
                .param("version", input.version())
                .param("category", input.categoryId(), java.sql.Types.OTHER)
                .update();
        if (changed == 0)
            throw FamilyGuard.conflict(
                    "La categoria del movimento è stata modificata. Aggiorna i movimenti e riapri la categorizzazione.");
        if (input.rememberMerchant())
            merchants.remember(family, actor, MerchantResolver.key(description), input.categoryId());
        classification.applyKeywordRule(family, actor, input.keywords(), input.categoryId(), description);
    }

    private List<AccountActivityItem> similarMovements(UUID family, UUID account, UUID movement) {
        var all = new ArrayList<AccountActivityItem>();
        for (int page = 0; ; page++) {
            var result = queries.activity(family, account, MovementDirection.ALL, page, 200);
            all.addAll(result.items());
            if (all.size() >= result.total()) break;
        }
        var current = all.stream()
                .filter(item -> item.id().equals(movement))
                .findFirst()
                .orElseThrow(FamilyGuard::missing);
        return all.stream()
                .filter(item -> item.id().equals(movement)
                        || item.refinementRequired()
                                && (item.merchantCategoryId() == null || item.categoryAutomatic())
                                && MerchantResolver.similar(current.merchant(), item.merchant()))
                .toList();
    }

    private String movementDescription(UUID family, UUID account, UUID movement) {
        guard.account(family, account, false);
        return jdbc.sql("SELECT description FROM movements WHERE family_id=:f AND account_id=:a AND id=:id")
                .param("f", family)
                .param("a", account)
                .param("id", movement)
                .query(String.class)
                .optional()
                .orElseThrow(FamilyGuard::missing);
    }

    public SimilarOccurrences similarMovementOccurrences(UUID family, UUID account, UUID movement) {
        return similarMovementOccurrences(family, account, movement, null);
    }

    /** Senza parole chiave: esercenti simili nello storico del conto. Con parole chiave: voci di tutta la famiglia. */
    public SimilarOccurrences similarMovementOccurrences(UUID family, UUID account, UUID movement, String keywords) {
        String words = MerchantKeywords.normalize(keywords);
        if (words == null)
            return new SimilarOccurrences(
                    similarMovements(family, account, movement).size());
        return new SimilarOccurrences(classification.keywordOccurrences(
                family, words, movementDescription(family, account, movement), movement, null, null));
    }

    @Transactional
    public SimilarOccurrences categorizeSimilarMovements(
            UUID family, UUID account, UUID movement, UUID actor, BulkCategoryAssignment input) {
        guard.lockFamily(family);
        jdbc.sql("SELECT id FROM accounts WHERE family_id=:f AND id=:a FOR UPDATE")
                .param("f", family)
                .param("a", account)
                .query(UUID.class)
                .optional()
                .orElseThrow(FamilyGuard::missing);
        if (input.categoryId() == null) throw new ImportFailure("Scegli una categoria per le occorrenze simili");
        String words = MerchantKeywords.normalize(input.keywords());
        if (words != null) {
            int count = classification.keywordOccurrences(
                    family, words, movementDescription(family, account, movement), movement, null, null);
            if (count == 0 || input.expectedCount() == null || input.expectedCount() != count)
                throw FamilyGuard.conflict("Le occorrenze sono cambiate. Riapri la categorizzazione.");
            categorize(
                    family,
                    account,
                    movement,
                    actor,
                    new MerchantCategoryAssignment(input.version(), input.categoryId(), false, words));
            return new SimilarOccurrences(count);
        }
        var matches = similarMovements(family, account, movement);
        if (input.expectedCount() == null || input.expectedCount() != matches.size())
            throw FamilyGuard.conflict("Le occorrenze sono cambiate. Riapri la categorizzazione.");
        var current = matches.stream()
                .filter(item -> item.id().equals(movement))
                .findFirst()
                .orElseThrow();
        categorize(
                family,
                account,
                movement,
                actor,
                new MerchantCategoryAssignment(input.version(), input.categoryId(), false));
        var others = matches.stream()
                .map(AccountActivityItem::id)
                .filter(id -> !id.equals(movement))
                .toList();
        if (!others.isEmpty())
            jdbc.sql("""
                UPDATE movements SET merchant_category_id=:c,merchant_category_version=merchant_category_version+1,
                    merchant_category_updated_at=CURRENT_TIMESTAMP,merchant_category_updated_by=:u,category_automatic=false
                WHERE family_id=:f AND account_id=:a AND id IN (:ids) AND (merchant_category_id IS NULL OR category_automatic)
                """)
                    .param("f", family)
                    .param("a", account)
                    .param("ids", others)
                    .param("c", input.categoryId())
                    .param("u", actor)
                    .update();
        merchants.remember(family, actor, current.merchant(), input.categoryId());
        return new SimilarOccurrences(matches.size());
    }
}
