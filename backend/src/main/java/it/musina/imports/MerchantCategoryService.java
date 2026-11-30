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
    public MerchantCategoryService(JdbcClient jdbc) { this.jdbc = jdbc; }
    private static MerchantCategory category(ResultSet rs, int row) throws SQLException {
        return new MerchantCategory(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("macrocategory"),
                rs.getString("subcategory"), rs.getObject("parent_id", UUID.class), rs.getBoolean("archived"));
    }
    public List<MerchantCategory> list(UUID family, boolean includeArchived) {
        return jdbc.sql("SELECT * FROM merchant_categories WHERE family_id=:f AND (:all OR NOT archived) ORDER BY catalog_order NULLS LAST,lower(name),id")
                .param("f", family).param("all", includeArchived).query(MerchantCategoryService::category).list();
    }
    private void lockFamily(UUID family) {
        jdbc.sql("SELECT id FROM families WHERE id=:f FOR UPDATE").param("f", family).query(UUID.class).single();
    }
    @Transactional
    public MerchantCategory create(UUID family, UUID actor, MerchantCategoryInput input) {
        String name = input.name().strip();
        if (name.isBlank() || name.length() > 80) throw new ImportFailure("Nome categoria non valido");
        if (input.parentId() != null) throw new ImportFailure("Sottocategorie non previste: scegli una categoria unica");
        lockFamily(family);
        var existing = jdbc.sql("SELECT * FROM merchant_categories WHERE family_id=:f AND lower(trim(name))=lower(:name)")
                .param("f", family).param("name", name).query(MerchantCategoryService::category).optional();
        if (existing.isPresent()) {
            var found = existing.get();
            jdbc.sql("UPDATE merchant_categories SET archived=false WHERE family_id=:f AND id=:id")
                    .param("f", family).param("id", found.id()).update();
            return new MerchantCategory(found.id(), found.name(), found.macrocategory(), null, null, false);
        }
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO merchant_categories(id,family_id,name,created_by,macrocategory) VALUES (:id,:f,:name,:actor,:name)")
                .param("id", id).param("f", family).param("name", name).param("actor", actor).update();
        return new MerchantCategory(id, name, name, null, null, false);
    }
    @Transactional
    public void remove(UUID family, UUID id) {
        lockFamily(family);
        if (!jdbc.sql("SELECT EXISTS(SELECT 1 FROM merchant_categories WHERE family_id=:f AND id=:id)")
                .param("f", family).param("id", id).query(Boolean.class).single())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Categoria non disponibile");
        jdbc.sql("""
                DELETE FROM merchant_categories c WHERE c.family_id=:f AND c.id=:id
                AND NOT EXISTS(SELECT 1 FROM movements m WHERE m.family_id=c.family_id AND m.merchant_category_id=c.id)
                """).param("f", family).param("id", id).update();
        jdbc.sql("UPDATE merchant_categories SET archived=true WHERE family_id=:f AND id=:id")
                .param("f", family).param("id", id).update();
    }
}
