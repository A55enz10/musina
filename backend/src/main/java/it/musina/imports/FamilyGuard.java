package it.musina.imports;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Lock e controlli di appartenenza alla famiglia condivisi da import, anteprime e movimenti. */
@Component
public class FamilyGuard {
    private final JdbcClient jdbc;

    public FamilyGuard(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void lockFamily(UUID family) {
        jdbc.sql("SELECT id FROM families WHERE id=:f FOR UPDATE")
                .param("f", family)
                .query(UUID.class)
                .single();
    }

    public void account(UUID family, UUID account, boolean write) {
        var archived = jdbc.sql(
                        "SELECT archived FROM accounts WHERE family_id=:f AND id=:a" + (write ? " FOR UPDATE" : ""))
                .param("f", family)
                .param("a", account)
                .query(Boolean.class)
                .optional()
                .orElseThrow(FamilyGuard::missing);
        if (write && archived) throw conflict("Il conto è archiviato. Riattivalo per importare.");
    }

    public static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Risorsa non trovata nella famiglia");
    }

    public static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    public void requireCategory(UUID family, UUID category) {
        if (!jdbc.sql("SELECT EXISTS(SELECT 1 FROM merchant_categories WHERE family_id=:f AND id=:id)")
                .param("f", family)
                .param("id", category)
                .query(Boolean.class)
                .single()) throw missing();
    }
}
