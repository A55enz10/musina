package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class MerchantCategoryService {
    private final JdbcClient jdbc;
    private final MerchantResolver merchants;
    private final ClassificationService classification;

    public MerchantCategoryService(JdbcClient jdbc, MerchantResolver merchants, ClassificationService classification) {
        this.jdbc = jdbc;
        this.merchants = merchants;
        this.classification = classification;
    }

    private static MerchantCategory category(ResultSet rs, int row) throws SQLException {
        return new MerchantCategory(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("macrocategory"),
                rs.getString("subcategory"),
                rs.getObject("parent_id", UUID.class),
                rs.getBoolean("archived"),
                rs.getString("system_key"),
                CategoryNature.valueOf(rs.getString("nature")));
    }

    public List<MerchantCategory> list(UUID family, boolean includeArchived) {
        return jdbc.sql(
                        "SELECT * FROM merchant_categories WHERE family_id=:f AND (:all OR NOT archived) ORDER BY catalog_order NULLS LAST,lower(name),id")
                .param("f", family)
                .param("all", includeArchived)
                .query(MerchantCategoryService::category)
                .list();
    }

    private void lockFamily(UUID family) {
        jdbc.sql("SELECT id FROM families WHERE id=:f FOR UPDATE")
                .param("f", family)
                .query(UUID.class)
                .single();
    }

    @Transactional
    public MerchantCategory create(UUID family, UUID actor, MerchantCategoryInput input) {
        String name = input.name().strip();
        if (name.isBlank() || name.length() > 80) throw new ImportFailure("Nome categoria non valido");
        if (input.parentId() != null)
            throw new ImportFailure("Sottocategorie non previste: scegli una categoria unica");
        lockFamily(family);
        var existing = jdbc.sql(
                        "SELECT * FROM merchant_categories WHERE family_id=:f AND lower(trim(name))=lower(:name)")
                .param("f", family)
                .param("name", name)
                .query(MerchantCategoryService::category)
                .optional();
        if (existing.isPresent()) {
            var found = existing.get();
            jdbc.sql("UPDATE merchant_categories SET archived=false WHERE family_id=:f AND id=:id")
                    .param("f", family)
                    .param("id", found.id())
                    .update();
            return new MerchantCategory(
                    found.id(),
                    found.name(),
                    found.macrocategory(),
                    null,
                    null,
                    false,
                    found.systemKey(),
                    found.nature());
        }
        UUID id = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO merchant_categories(id,family_id,name,created_by,macrocategory) VALUES (:id,:f,:name,:actor,:name)")
                .param("id", id)
                .param("f", family)
                .param("name", name)
                .param("actor", actor)
                .update();
        return new MerchantCategory(id, name, name, null, null, false, null, CategoryNature.CONSUMPTION);
    }

    @Transactional
    public void remove(UUID family, UUID id) {
        lockFamily(family);
        var systemKey = jdbc.sql(
                        "SELECT coalesce(system_key,'') FROM merchant_categories WHERE family_id=:f AND id=:id")
                .param("f", family)
                .param("id", id)
                .query(String.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Categoria non disponibile"));
        if (!systemKey.isEmpty())
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Categoria di sistema usata dal riconoscimento automatico: non rimovibile.");
        jdbc.sql("""
                DELETE FROM merchant_categories c WHERE c.family_id=:f AND c.id=:id
                AND NOT EXISTS(SELECT 1 FROM movements m WHERE m.family_id=c.family_id AND m.merchant_category_id=c.id)
                """).param("f", family).param("id", id).update();
        jdbc.sql("UPDATE merchant_categories SET archived=true WHERE family_id=:f AND id=:id")
                .param("f", family)
                .param("id", id)
                .update();
    }

    /** Cambia la natura economica: vale per tutti i movimenti della categoria, nel report e nei filtri. */
    @Transactional
    public MerchantCategory updateNature(UUID family, UUID id, CategoryNatureInput input) {
        lockFamily(family);
        int changed = jdbc.sql("UPDATE merchant_categories SET nature=:n WHERE family_id=:f AND id=:id")
                .param("n", input.nature().name())
                .param("f", family)
                .param("id", id)
                .update();
        if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Categoria non disponibile");
        return jdbc.sql("SELECT * FROM merchant_categories WHERE family_id=:f AND id=:id")
                .param("f", family)
                .param("id", id)
                .query(MerchantCategoryService::category)
                .single();
    }

    public List<KeywordRule> keywordRules(UUID family) {
        return jdbc.sql("""
                SELECT r.keywords,r.category_id,c.name,r.updated_at FROM merchant_keyword_rules r
                JOIN merchant_categories c ON c.family_id=r.family_id AND c.id=r.category_id
                WHERE r.family_id=:f ORDER BY r.keywords
                """)
                .param("f", family)
                .query((rs, row) -> new KeywordRule(
                        rs.getString("keywords"),
                        rs.getObject("category_id", UUID.class),
                        rs.getString("name"),
                        rs.getObject("updated_at", java.time.OffsetDateTime.class)))
                .list();
    }

    /** Crea o cambia una regola e riclassifica subito le voci non manuali della famiglia. */
    @Transactional
    public KeywordRule saveKeywordRule(UUID family, UUID actor, KeywordRuleInput input) {
        String words = MerchantKeywords.normalize(input.keywords());
        if (words == null) throw new ImportFailure("Inserisci da 1 a 12 parole chiave");
        lockFamily(family);
        if (!jdbc.sql("SELECT EXISTS(SELECT 1 FROM merchant_categories WHERE family_id=:f AND id=:c AND NOT archived)")
                .param("f", family)
                .param("c", input.categoryId())
                .query(Boolean.class)
                .single()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Categoria non disponibile");
        merchants.rememberKeywords(family, actor, words, input.categoryId());
        classification.reclassifyFamily(family, actor);
        return keywordRules(family).stream()
                .filter(rule -> rule.keywords().equals(words))
                .findFirst()
                .orElseThrow();
    }

    /**
     * Ricalcolo esplicito: riapplica regole e categorie di sistema a movimenti e anteprime aperte della famiglia,
     * senza toccare le scelte manuali.
     */
    @Transactional
    public void reclassify(UUID family, UUID actor) {
        lockFamily(family);
        classification.reclassifyFamily(family, actor);
    }

    /** Elimina la regola: le voci assegnate automaticamente tornano al riconoscimento con le regole rimaste. */
    @Transactional
    public void deleteKeywordRule(UUID family, UUID actor, String keywords) {
        String words = MerchantKeywords.normalize(keywords);
        if (words == null) throw new ImportFailure("Inserisci da 1 a 12 parole chiave");
        lockFamily(family);
        int removed = jdbc.sql("DELETE FROM merchant_keyword_rules WHERE family_id=:f AND keywords=:k")
                .param("f", family)
                .param("k", words)
                .update();
        if (removed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Regola non trovata");
        classification.reclassifyFamily(family, actor);
    }
}
