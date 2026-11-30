package it.musina.accounts;

import static it.musina.accounts.AccountModels.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class AccountRepository {
    enum Entity {
        PERSON("persons"),
        ACCOUNT("accounts"),
        GROUP("account_groups");
        final String table;

        Entity(String table) {
            this.table = table;
        }
    }

    enum Link {
        OWNER("account_owners", "account_id", "person_id"),
        PERSON("group_persons", "group_id", "person_id"),
        ACCOUNT("group_accounts", "group_id", "account_id");
        final String table, parent, child;

        Link(String table, String parent, String child) {
            this.table = table;
            this.parent = parent;
            this.child = child;
        }
    }

    private final JdbcClient jdbc;

    public AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void lockFamily(UUID family) {
        jdbc.sql("SELECT id FROM families WHERE id = :family FOR UPDATE")
                .param("family", family)
                .query(UUID.class)
                .single();
    }

    void lockAccount(UUID family, UUID id) {
        jdbc.sql("SELECT id FROM accounts WHERE family_id=:family AND id=:id FOR UPDATE")
                .param("family", family)
                .param("id", id)
                .query(UUID.class)
                .optional()
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Risorsa non trovata nella famiglia"));
    }

    boolean hasOwnedAccounts(UUID family, UUID id) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM account_owners WHERE family_id=:family AND person_id=:id)")
                .param("family", family)
                .param("id", id)
                .query(Boolean.class)
                .single();
    }

    void deleteAccount(UUID family, UUID id) {
        // Le FK del batch eliminano righe e provenienze prima dei movimenti.
        for (String table : List.of("import_batches", "movements", "group_accounts", "account_owners"))
            jdbc.sql("DELETE FROM " + table + " WHERE family_id=:family AND account_id=:id")
                    .param("family", family)
                    .param("id", id)
                    .update();
        jdbc.sql("DELETE FROM accounts WHERE family_id=:family AND id=:id")
                .param("family", family)
                .param("id", id)
                .update();
    }

    void deletePerson(UUID family, UUID id) {
        jdbc.sql("DELETE FROM group_persons WHERE family_id=:family AND person_id=:id")
                .param("family", family)
                .param("id", id)
                .update();
        jdbc.sql("DELETE FROM persons WHERE family_id=:family AND id=:id")
                .param("family", family)
                .param("id", id)
                .update();
    }

    void deleteGroup(UUID family, UUID id) {
        for (String table : List.of("group_persons", "group_accounts"))
            jdbc.sql("DELETE FROM " + table + " WHERE family_id=:family AND group_id=:id")
                    .param("family", family)
                    .param("id", id)
                    .update();
        jdbc.sql("DELETE FROM account_groups WHERE family_id=:family AND id=:id")
                .param("family", family)
                .param("id", id)
                .update();
    }

    void require(Entity entity, UUID family, UUID id) {
        if (!jdbc.sql("SELECT EXISTS(SELECT 1 FROM " + entity.table + " WHERE family_id = :family AND id = :id)")
                .param("family", family)
                .param("id", id)
                .query(Boolean.class)
                .single()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Risorsa non trovata nella famiglia");
        }
    }

    List<PersonView> persons(UUID family) {
        return jdbc.sql("SELECT id, name, archived FROM persons WHERE family_id = :family ORDER BY name, id")
                .param("family", family)
                .query((rs, row) ->
                        new PersonView(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("archived")))
                .list();
    }

    PersonView person(UUID family, UUID id) {
        require(Entity.PERSON, family, id);
        return jdbc.sql("SELECT id, name, archived FROM persons WHERE family_id = :family AND id = :id")
                .param("family", family)
                .param("id", id)
                .query((rs, row) -> new PersonView(id, rs.getString("name"), rs.getBoolean("archived")))
                .single();
    }

    List<AccountView> accounts(UUID family) {
        return jdbc.sql("SELECT * FROM accounts WHERE family_id = :family ORDER BY name, id")
                .param("family", family)
                .query((rs, row) -> accountRow(rs, family))
                .list();
    }

    AccountView account(UUID family, UUID id) {
        require(Entity.ACCOUNT, family, id);
        return jdbc.sql("SELECT * FROM accounts WHERE family_id = :family AND id = :id")
                .param("family", family)
                .param("id", id)
                .query((rs, row) -> accountRow(rs, family))
                .single();
    }

    private AccountView accountRow(ResultSet rs, UUID family) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        return new AccountView(
                id,
                rs.getString("name"),
                OwnershipType.valueOf(rs.getString("ownership_type")),
                links(Link.OWNER, family, id),
                rs.getString("currency"),
                rs.getBoolean("archived"));
    }

    List<UUID> groupIds(UUID family) {
        return jdbc.sql("SELECT id FROM account_groups WHERE family_id = :family ORDER BY name, id")
                .param("family", family)
                .query(UUID.class)
                .list();
    }

    GroupView group(UUID family, UUID id, List<AccountView> effective) {
        require(Entity.GROUP, family, id);
        return jdbc.sql("SELECT name, archived FROM account_groups WHERE family_id = :family AND id = :id")
                .param("family", family)
                .param("id", id)
                .query((rs, row) -> new GroupView(
                        id,
                        rs.getString("name"),
                        rs.getBoolean("archived"),
                        links(Link.PERSON, family, id),
                        links(Link.ACCOUNT, family, id),
                        effective))
                .single();
    }

    List<UUID> links(Link link, UUID family, UUID id) {
        return jdbc.sql("SELECT " + link.child + " FROM " + link.table + " WHERE family_id = :family AND " + link.parent
                        + " = :id ORDER BY " + link.child)
                .param("family", family)
                .param("id", id)
                .query(UUID.class)
                .list();
    }

    void save(Entity entity, UUID family, UUID id, String name, boolean archived, boolean create) {
        String sql = create
                ? "INSERT INTO " + entity.table + "(family_id,id,name,archived) VALUES (:family,:id,:name,:archived)"
                : "UPDATE " + entity.table + " SET name=:name, archived=:archived WHERE family_id=:family AND id=:id";
        jdbc.sql(sql)
                .param("family", family)
                .param("id", id)
                .param("name", name.strip())
                .param("archived", archived)
                .update();
    }

    void saveAccount(UUID family, UUID id, AccountInput input, boolean create) {
        String sql = create ? """
                INSERT INTO accounts(family_id,id,name,archived,ownership_type)
                VALUES (:family,:id,:name,:archived,:type)
                """ : """
                UPDATE accounts SET name=:name,archived=:archived,ownership_type=:type
                WHERE family_id=:family AND id=:id
                """;
        jdbc.sql(sql)
                .param("family", family)
                .param("id", id)
                .param("name", input.name().strip())
                .param("archived", input.archived())
                .param("type", input.ownershipType().name())
                .update();
    }

    void replace(Link link, UUID family, UUID id, List<UUID> requested) {
        List<UUID> existing = links(link, family, id);
        for (UUID child : existing) {
            if (!requested.contains(child))
                jdbc.sql("DELETE FROM " + link.table + " WHERE family_id=:family AND " + link.parent + "=:id AND "
                                + link.child + "=:child")
                        .param("family", family)
                        .param("id", id)
                        .param("child", child)
                        .update();
        }
        for (UUID child : requested) {
            if (!existing.contains(child))
                jdbc.sql("INSERT INTO " + link.table + "(family_id," + link.parent + "," + link.child
                                + ") VALUES (:family,:id,:child)")
                        .param("family", family)
                        .param("id", id)
                        .param("child", child)
                        .update();
        }
    }

    List<AccountView> resolve(UUID family, List<UUID> persons, List<UUID> accounts) {
        // Sentinella soltanto per IN vuoti: non viene mai persistita.
        var empty = List.of(new UUID(0, 0));
        return jdbc.sql("""
                SELECT a.* FROM accounts a WHERE a.family_id = :family AND a.id IN (
                    SELECT ga.id FROM accounts ga WHERE :hasAccounts AND ga.family_id = :family AND ga.id IN (:accounts)
                    UNION
                    SELECT ao.account_id FROM account_owners ao JOIN accounts pa
                      ON pa.family_id = ao.family_id AND pa.id = ao.account_id
                    WHERE :hasPersons AND ao.family_id = :family AND ao.person_id IN (:persons) AND pa.ownership_type = 'PERSONAL'
                ) ORDER BY a.name, a.id
                """)
                .param("family", family)
                .param("hasPersons", !persons.isEmpty())
                .param("hasAccounts", !accounts.isEmpty())
                .param("persons", persons.isEmpty() ? empty : persons)
                .param("accounts", accounts.isEmpty() ? empty : accounts)
                .query((rs, row) -> accountRow(rs, family))
                .list();
    }
}
