package it.musina.accounts;

import static it.musina.accounts.AccountModels.*;
import static org.assertj.core.api.Assertions.*;

import it.musina.identity.IdentityRepository;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.config.import=",
            "server.address=127.0.0.1",
            "MUSINA_BOOTSTRAP_USERNAME=accounts.bootstrap",
            "MUSINA_BOOTSTRAP_PASSWORD=synthetic-bootstrap-password",
            "MUSINA_BOOTSTRAP_FAMILY=Famiglia sintetica"
        })
class AccountsIntegrationTest {
    @Container
    static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.7")
            .withDatabaseName("musina_accounts_test")
            .withUsername("musina_test")
            .withPassword("synthetic-test-only-password")
            .withLabel("it.musina.purpose", "accounts-tests");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
        registry.add("spring.datasource.username", DATABASE::getUsername);
        registry.add("spring.datasource.password", DATABASE::getPassword);
    }

    @LocalServerPort
    int port;

    @Autowired
    AccountService service;

    @Autowired
    it.musina.imports.ImportService imports;

    @Autowired
    it.musina.movements.MovementQueryService movementQueries;

    @Autowired
    GroupAccountResolver resolver;

    @Autowired
    IdentityRepository identity;

    @Autowired
    PasswordEncoder passwords;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ObjectMapper json;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    DataSource dataSource;

    @Autowired
    Flyway flyway;

    @Test
    void deletesAccountAndAllHistoryButPreservesPeopleGroupsAndOtherAccounts() throws Exception {
        Fixture f = fixture();
        var p = person(f, "Titolare conservato");
        var a = account(f, "Da eliminare", OwnershipType.PERSONAL, p);
        var other = account(f, "Da conservare", OwnershipType.PERSONAL, p);
        var group = service.saveGroup(
                f.family,
                null,
                new GroupInput("Gruppo conservato", List.of(p.id()), List.of(a.id(), other.id()), false));
        UUID actor = jdbc.sql("SELECT id FROM app_users WHERE username=:name")
                .param("name", f.username)
                .query(UUID.class)
                .single();
        byte[] bytes =
                "!Type:Bank\nD03/02/2025\nT-10,30\nPSintetico\n^\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var batch = imports.upload(f.family, a.id(), actor, "mps-qif-bank-v1", bytes);
        imports.confirm(f.family, batch.id(), new it.musina.imports.ImportModels.ConfirmInput(1, true));
        var preview = imports.upload(
                f.family,
                a.id(),
                actor,
                "mps-qif-bank-v1",
                "!Type:Bank\nD03/03/2025\nT-2,00\nPAnteprima sintetica\n^\n"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var kept = imports.upload(f.family, other.id(), actor, "mps-qif-bank-v1", bytes);
        imports.confirm(f.family, kept.id(), new it.musina.imports.ImportModels.ConfirmInput(1, true));
        assertThat(loggedIn(f)
                        .send("DELETE", "/api/accounts/" + a.id(), Map.of(), true)
                        .statusCode())
                .isEqualTo(204);
        for (String table : List.of(
                "import_batches", "import_rows", "movement_sources", "movements", "account_owners", "group_accounts"))
            assertThat(jdbc.sql("SELECT count(*) FROM " + table + " WHERE family_id=:f AND account_id=:a")
                            .param("f", f.family)
                            .param("a", a.id())
                            .query(Long.class)
                            .single())
                    .as(table)
                    .isZero();
        assertThat(imports.list(f.family, null))
                .extracting(it.musina.imports.ImportModels.BatchView::id)
                .containsExactly(kept.id());
        assertThat(imports.original(f.family, kept.id()).bytes()).isEqualTo(bytes);
        assertThat(service.accounts(f.family)).extracting(AccountView::id).containsExactly(other.id());
        assertThat(service.person(f.family, p.id()).name()).isEqualTo("Titolare conservato");
        assertThat(service.group(f.family, group.id()).accountIds()).containsExactly(other.id());
        assertThat(ids(resolver.resolve(f.family, group.id()))).containsExactly(other.id());
        Browser browser = loggedIn(f);
        for (UUID id : List.of(batch.id(), preview.id()))
            assertThat(browser.get("/api/imports/" + id + "/original").statusCode())
                    .isEqualTo(404);
        assertThat(browser.get("/api/accounts/" + a.id() + "/summary").statusCode())
                .isEqualTo(404);
        assertThat(browser.send("DELETE", "/api/accounts/" + a.id(), Map.of(), true)
                        .statusCode())
                .isEqualTo(404);
    }

    @Test
    void personDeletionIsBlockedEvenForArchivedJointAccountsThenRemovesOnlyMemberships() throws Exception {
        Fixture f = fixture();
        var p = person(f, "Persona da eliminare");
        var q = person(f, "Altra persona");
        var a = account(f, "Cointestato archiviato", OwnershipType.JOINT, p, q);
        service.saveAccount(
                f.family, a.id(), new AccountInput(a.name(), OwnershipType.JOINT, List.of(p.id(), q.id()), true));
        var group = service.saveGroup(
                f.family, null, new GroupInput("Gruppo", List.of(p.id(), q.id()), List.of(a.id()), false));
        Browser browser = loggedIn(f);
        var blocked = browser.send("DELETE", "/api/persons/" + p.id(), Map.of(), true);
        assertThat(blocked.statusCode()).isEqualTo(409);
        assertThat(blocked.body()).contains("Elimina prima");
        assertThat(service.group(f.family, group.id()).personIds()).contains(p.id());
        assertThat(service.account(f.family, a.id()).ownerIds()).containsExactlyInAnyOrder(p.id(), q.id());
        service.deleteAccount(f.family, a.id());
        assertThat(browser.send("DELETE", "/api/persons/" + p.id(), Map.of(), true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(service.persons(f.family)).extracting(PersonView::id).containsExactly(q.id());
        assertThat(service.group(f.family, group.id()).personIds()).containsExactly(q.id());
        assertThat(browser.get("/api/persons/" + p.id()).statusCode()).isEqualTo(404);
    }

    @Test
    void deletingGroupPreservesItsPeopleAccountsAndHistory() throws Exception {
        Fixture f = fixture();
        var p = person(f, "Persona");
        var a = account(f, "Conto", OwnershipType.PERSONAL, p);
        var group =
                service.saveGroup(f.family, null, new GroupInput("Gruppo", List.of(p.id()), List.of(a.id()), false));
        var kept = service.saveGroup(
                f.family, null, new GroupInput("Altro gruppo", List.of(p.id()), List.of(a.id()), false));
        UUID actor = jdbc.sql("SELECT id FROM app_users WHERE username=:name")
                .param("name", f.username)
                .query(UUID.class)
                .single();
        byte[] bytes =
                "!Type:Bank\nD03/02/2025\nT-10,30\nPSintetico\n^\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var batch = imports.upload(f.family, a.id(), actor, "mps-qif-bank-v1", bytes);
        imports.confirm(f.family, batch.id(), new it.musina.imports.ImportModels.ConfirmInput(1, true));
        assertThat(loggedIn(f)
                        .send("DELETE", "/api/groups/" + group.id(), Map.of(), true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(imports.original(f.family, batch.id()).bytes()).isEqualTo(bytes);
        assertThat(movementQueries
                        .movements(
                                f.family,
                                a.id(),
                                it.musina.imports.ImportModels.DateKind.OPERATION,
                                null,
                                null,
                                null,
                                0,
                                50)
                        .total())
                .isEqualTo(1);
        assertThat(service.groups(f.family)).extracting(GroupView::id).containsExactly(kept.id());
        assertThat(service.account(f.family, a.id()).ownerIds()).containsExactly(p.id());
        assertThat(service.person(f.family, p.id()).name()).isEqualTo("Persona");
        assertThat(ids(resolver.resolve(f.family, kept.id()))).containsExactly(a.id());
        for (String table : List.of("group_accounts", "group_persons"))
            assertThat(jdbc.sql("SELECT count(*) FROM " + table + " WHERE group_id=:id")
                            .param("id", group.id())
                            .query(Long.class)
                            .single())
                    .isZero();
    }

    @Test
    void failedDeletionRollsBackHistoryAndRelationships() {
        Fixture f = fixture();
        var p = person(f, "Persona");
        var a = account(f, "Conto", OwnershipType.PERSONAL, p);
        var group =
                service.saveGroup(f.family, null, new GroupInput("Gruppo", List.of(p.id()), List.of(a.id()), false));
        UUID actor = jdbc.sql("SELECT id FROM app_users WHERE username=:name")
                .param("name", f.username)
                .query(UUID.class)
                .single();
        byte[] bytes =
                "!Type:Bank\nD03/02/2025\nT-10,30\nPSintetico\n^\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var batch = imports.upload(f.family, a.id(), actor, "mps-qif-bank-v1", bytes);
        imports.confirm(f.family, batch.id(), new it.musina.imports.ImportModels.ConfirmInput(1, true));
        assertThatThrownBy(() -> tx(() -> {
                    service.deleteAccount(f.family, a.id());
                    throw new IllegalStateException("Errore simulato");
                }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(service.account(f.family, a.id()).ownerIds()).containsExactly(p.id());
        assertThat(service.group(f.family, group.id()).accountIds()).containsExactly(a.id());
        assertThat(imports.original(f.family, batch.id()).bytes()).isEqualTo(bytes);
        assertThat(movementQueries
                        .movements(
                                f.family,
                                a.id(),
                                it.musina.imports.ImportModels.DateKind.OPERATION,
                                null,
                                null,
                                null,
                                0,
                                50)
                        .total())
                .isEqualTo(1);
    }

    @Test
    void allDeletesRequireAuthenticationCsrfAndFamilyOwnership() throws Exception {
        Fixture own = fixture(), foreign = fixture();
        var p = person(foreign, "Persona esterna");
        var a = account(foreign, "Conto esterno", OwnershipType.PERSONAL, p);
        var g = service.saveGroup(
                foreign.family, null, new GroupInput("Gruppo esterno", List.of(p.id()), List.of(a.id()), false));
        Browser anonymous = new Browser(), member = loggedIn(own);
        for (String path : List.of("/api/accounts/" + a.id(), "/api/persons/" + p.id(), "/api/groups/" + g.id())) {
            assertThat(anonymous.send("DELETE", path, Map.of(), true).statusCode())
                    .as(path)
                    .isEqualTo(401);
            assertThat(member.send("DELETE", path, Map.of(), false).statusCode())
                    .as(path)
                    .isEqualTo(403);
            assertThat(member.send("DELETE", path, Map.of(), true).statusCode())
                    .as(path)
                    .isEqualTo(404);
        }
        assertThat(service.person(foreign.family, p.id())).isNotNull();
        assertThat(service.account(foreign.family, a.id())).isNotNull();
        assertThat(service.group(foreign.family, g.id()).accountIds()).containsExactly(a.id());
    }

    @Test
    void dynamicPersonsExcludeJointAccountsAndDeduplicateExplicitAccounts() {
        Fixture f = fixture();
        PersonView p = person(f, "Persona uno"), q = person(f, "Persona due");
        var a = account(f, "Personale iniziale", OwnershipType.PERSONAL, p);
        var joint = account(f, "Cointestato", OwnershipType.JOINT, p, q);
        GroupView group = service.saveGroup(
                f.family, null, new GroupInput("Gruppo sintetico", List.of(p.id()), List.of(a.id()), false));
        assertThat(ids(resolver.resolve(f.family, group.id()))).containsExactly(a.id());
        var later = account(f, "Nuovo personale", OwnershipType.PERSONAL, p);
        assertThat(ids(resolver.resolve(f.family, group.id()))).containsExactlyInAnyOrder(a.id(), later.id());
        assertThat(ids(resolver.preview(f.family, List.of(p.id(), q.id()), List.of())))
                .doesNotContain(joint.id());
        service.saveGroup(
                f.family,
                group.id(),
                new GroupInput("Gruppo", List.of(p.id(), q.id()), List.of(a.id(), joint.id()), false));
        assertThat(ids(resolver.resolve(f.family, group.id())))
                .containsExactlyInAnyOrder(a.id(), later.id(), joint.id());
        assertThat(jdbc.sql("SELECT count(*) FROM group_accounts WHERE group_id=:id")
                        .param("id", group.id())
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
        assertThat(ids(resolver.preview(f.family, List.of(), List.of()))).isEmpty();
    }

    @Test
    void changingOwnershipAndArchivingPreservesAssociationsAndCurrentHistoricalScope() {
        Fixture f = fixture();
        PersonView p = person(f, "Uno"), q = person(f, "Due");
        var account = account(f, "Conto", OwnershipType.PERSONAL, p);
        var group = service.saveGroup(f.family, null, new GroupInput("Gruppo", List.of(p.id()), List.of(), false));
        service.saveAccount(
                f.family, account.id(), new AccountInput("Conto", OwnershipType.JOINT, List.of(p.id(), q.id()), false));
        assertThat(resolver.resolve(f.family, group.id())).isEmpty();
        service.saveGroup(
                f.family, group.id(), new GroupInput("Gruppo", List.of(p.id()), List.of(account.id()), false));
        service.savePerson(f.family, p.id(), new PersonInput("Uno archiviato", true));
        service.saveAccount(
                f.family,
                account.id(),
                new AccountInput("Conto archiviato", OwnershipType.JOINT, List.of(p.id(), q.id()), true));
        service.saveGroup(
                f.family,
                group.id(),
                new GroupInput("Gruppo archiviato", List.of(p.id()), List.of(account.id()), true));
        flyway.validate();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        GroupView persisted = service.group(f.family, group.id());
        assertThat(persisted.archived()).isTrue();
        assertThat(persisted.personIds()).containsExactly(p.id());
        assertThat(persisted.accountIds()).containsExactly(account.id());
        assertThat(persisted.effectiveAccounts()).hasSize(1);
        assertThat(persisted.effectiveAccounts().getFirst().archived()).isTrue();
        assertThat(service.account(f.family, account.id()).ownerIds()).containsExactlyInAnyOrder(p.id(), q.id());
        service.saveGroup(f.family, group.id(), new GroupInput("Solo persona due", List.of(q.id()), List.of(), false));
        assertThat(resolver.resolve(f.family, group.id())).isEmpty();
        service.saveAccount(
                f.family,
                account.id(),
                new AccountInput("Ora personale", OwnershipType.PERSONAL, List.of(q.id()), true));
        assertThat(ids(resolver.resolve(f.family, group.id()))).containsExactly(account.id());
        assertThat(service.person(f.family, p.id()).archived()).isTrue();
    }

    @Test
    void memberCanPersistAndModifyEveryEntityOverRealHttpWithCsrf() throws Exception {
        Fixture f = fixture();
        Browser browser = loggedIn(f);
        JsonNode person =
                created(browser.send("POST", "/api/persons", Map.of("name", "Persona HTTP", "archived", false), true));
        String p = person.get("id").asText();
        JsonNode account = created(browser.send(
                "POST",
                "/api/accounts",
                Map.of("name", "Conto HTTP", "ownershipType", "PERSONAL", "ownerIds", List.of(p), "archived", false),
                true));
        String a = account.get("id").asText();
        JsonNode group = created(browser.send(
                "POST",
                "/api/groups",
                Map.of("name", "Gruppo HTTP", "personIds", List.of(p), "accountIds", List.of(a), "archived", false),
                true));
        String g = group.get("id").asText();
        assertThat(group.get("effectiveAccounts").size()).isEqualTo(1);
        var timestamp = jdbc.sql("SELECT inserted_at FROM group_accounts WHERE group_id=:id")
                .param("id", UUID.fromString(g))
                .query(java.time.OffsetDateTime.class)
                .single();
        assertThat(browser.send(
                                "PUT",
                                "/api/groups/" + g,
                                Map.of(
                                        "name",
                                        "Gruppo aggiornato",
                                        "personIds",
                                        List.of(p),
                                        "accountIds",
                                        List.of(a),
                                        "archived",
                                        true),
                                true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(jdbc.sql("SELECT inserted_at FROM group_accounts WHERE group_id=:id")
                        .param("id", UUID.fromString(g))
                        .query(java.time.OffsetDateTime.class)
                        .single())
                .isEqualTo(timestamp);
        Browser fresh = loggedIn(f);
        for (String path : List.of("/api/persons", "/api/accounts", "/api/groups", "/api/groups/" + g + "/accounts"))
            assertThat(fresh.get(path).statusCode()).as(path).isEqualTo(200);
        assertThat(fresh.get("/api/groups/" + g).body()).contains("Gruppo aggiornato", "true");
        assertThat(fresh.send("PUT", "/api/persons/" + p, Map.of("name", "Persona modificata", "archived", true), true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(fresh.send(
                                "PUT",
                                "/api/accounts/" + a,
                                Map.of(
                                        "name",
                                        "Conto modificato",
                                        "ownershipType",
                                        "PERSONAL",
                                        "ownerIds",
                                        List.of(p),
                                        "archived",
                                        true),
                                true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(fresh.get("/api/accounts/" + a).body()).contains("Conto modificato");
        assertThat(fresh.get("/api/persons/" + p).body()).contains("Persona modificata");
        assertThat(fresh.get("/api/openapi").body()).contains("/api/groups/preview", "ownerIds", "personIds");
    }

    @Test
    void allEndpointsDenyAnonymousAndMutationsWithoutCsrfAndForeignResources() throws Exception {
        Fixture own = fixture(), foreign = fixture();
        var p = person(foreign, "Persona esterna");
        var a = account(foreign, "Conto esterno", OwnershipType.PERSONAL, p);
        var g = service.saveGroup(
                foreign.family, null, new GroupInput("Gruppo esterno", List.of(p.id()), List.of(a.id()), false));
        Browser anonymous = new Browser(), member = loggedIn(own);
        Map<String, Object> personBody = Map.of("name", "Persona", "archived", false);
        Map<String, Object> accountBody =
                Map.of("name", "Conto", "ownershipType", "PERSONAL", "ownerIds", List.of(p.id()), "archived", false);
        Map<String, Object> groupBody = Map.of(
                "name", "Gruppo", "personIds", List.of(p.id()), "accountIds", List.of(a.id()), "archived", false);
        Map<String, Object> previewBody = Map.of("personIds", List.of(p.id()), "accountIds", List.of(a.id()));
        for (String path : List.of(
                "/api/persons",
                "/api/accounts",
                "/api/groups",
                "/api/persons/" + p.id(),
                "/api/accounts/" + a.id(),
                "/api/groups/" + g.id(),
                "/api/groups/" + g.id() + "/accounts"))
            assertThat(anonymous.get(path).statusCode()).as(path).isEqualTo(401);
        for (var endpoint : Map.of(
                        "/api/persons",
                        personBody,
                        "/api/accounts",
                        accountBody,
                        "/api/groups",
                        groupBody,
                        "/api/groups/preview",
                        previewBody)
                .entrySet()) {
            assertThat(anonymous
                            .send("POST", endpoint.getKey(), endpoint.getValue(), true)
                            .statusCode())
                    .isEqualTo(401);
            assertThat(member.send("POST", endpoint.getKey(), endpoint.getValue(), false)
                            .statusCode())
                    .isEqualTo(403);
        }
        for (var endpoint : Map.of(
                        "/api/persons/" + p.id(),
                        personBody,
                        "/api/accounts/" + a.id(),
                        accountBody,
                        "/api/groups/" + g.id(),
                        groupBody)
                .entrySet()) {
            assertThat(anonymous
                            .send("PUT", endpoint.getKey(), endpoint.getValue(), true)
                            .statusCode())
                    .isEqualTo(401);
            assertThat(member.send("PUT", endpoint.getKey(), endpoint.getValue(), false)
                            .statusCode())
                    .isEqualTo(403);
            assertThat(member.send("PUT", endpoint.getKey(), endpoint.getValue(), true)
                            .statusCode())
                    .isEqualTo(404);
            var denied = member.get(endpoint.getKey());
            assertThat(denied.statusCode()).isEqualTo(404);
            assertThat(denied.body()).doesNotContain("esterna", "esterno", foreign.family.toString());
        }
        assertThat(member.get("/api/groups/" + g.id() + "/accounts").statusCode())
                .isEqualTo(404);
        assertThat(member.send("POST", "/api/accounts", accountBody, true).statusCode())
                .isEqualTo(404);
        assertThat(member.send("POST", "/api/groups", groupBody, true).statusCode())
                .isEqualTo(404);
        assertThat(member.send("POST", "/api/groups/preview", previewBody, true).statusCode())
                .isEqualTo(404);
        for (String path : List.of("/api/groups", "/api/groups/preview")) {
            var foreignAccountOnly = new HashMap<String, Object>();
            foreignAccountOnly.put("personIds", List.of());
            foreignAccountOnly.put("accountIds", List.of(a.id()));
            if (path.equals("/api/groups")) {
                foreignAccountOnly.put("name", "Non salvare");
                foreignAccountOnly.put("archived", false);
            }
            assertThat(member.send("POST", path, foreignAccountOnly, true).statusCode())
                    .isEqualTo(404);
        }
        for (String path : List.of("/api/persons", "/api/accounts", "/api/groups"))
            assertThat(json.readTree(member.get(path).body()).size()).isZero();
        assertThat(member.get("/api/admin/users").statusCode()).isEqualTo(403);
    }

    @Test
    void invalidRequestsAreRejectedAndUpdatesRollbackWithoutChangingAssociations() throws Exception {
        Fixture f = fixture();
        var p = person(f, "Uno");
        var q = person(f, "Due");
        var a = account(f, "Originale", OwnershipType.PERSONAL, p);
        var g = service.saveGroup(f.family, null, new GroupInput("Originale", List.of(p.id()), List.of(a.id()), false));
        Browser browser = loggedIn(f);
        for (Object body : List.of(
                Map.of("name", "Errato", "ownershipType", "JOINT", "ownerIds", List.of(p.id()), "archived", false),
                Map.of(
                        "name",
                        "Errato",
                        "ownershipType",
                        "PERSONAL",
                        "ownerIds",
                        List.of(p.id(), q.id()),
                        "archived",
                        false),
                Map.of(
                        "name",
                        "Errato",
                        "ownershipType",
                        "JOINT",
                        "ownerIds",
                        List.of(p.id(), p.id()),
                        "archived",
                        false),
                Map.of("name", "Errato", "ownershipType", "PERSONAL", "ownerIds", List.of(), "archived", false)))
            assertThat(browser.send("PUT", "/api/accounts/" + a.id(), body, true)
                            .statusCode())
                    .isEqualTo(400);
        assertThat(browser.send("POST", "/api/persons", Map.of("name", " ", "archived", false), true)
                        .statusCode())
                .isEqualTo(400);
        assertThat(browser.send("POST", "/api/persons", Map.of("name", "Manca archived"), true)
                        .statusCode())
                .isEqualTo(400);
        assertThat(browser.send(
                                "PUT",
                                "/api/groups/" + g.id(),
                                Map.of(
                                        "name",
                                        "Non salvare",
                                        "personIds",
                                        List.of(q.id()),
                                        "accountIds",
                                        List.of(UUID.randomUUID()),
                                        "archived",
                                        true),
                                true)
                        .statusCode())
                .isEqualTo(404);
        assertThat(browser.send(
                                "POST",
                                "/api/groups/preview",
                                Map.of("personIds", List.of(p.id(), p.id()), "accountIds", List.of()),
                                true)
                        .statusCode())
                .isEqualTo(400);
        assertThat(service.account(f.family, a.id()).name()).isEqualTo("Originale");
        assertThat(service.account(f.family, a.id()).ownerIds()).containsExactly(p.id());
        assertThat(service.group(f.family, g.id()).personIds()).containsExactly(p.id());
        assertThat(service.group(f.family, g.id()).name()).isEqualTo("Originale");
    }

    @Test
    void databaseEnforcesDeferredOwnershipAndCompositeFamilyForeignKeys() {
        Fixture f = fixture(), other = fixture();
        var p = person(f, "Uno");
        var q = person(f, "Due");
        var foreign = person(other, "Esterno");
        var a = account(f, "Personale", OwnershipType.PERSONAL, p);
        var joint = account(f, "Joint", OwnershipType.JOINT, p, q);
        var group =
                service.saveGroup(f.family, null, new GroupInput("Gruppo", List.of(p.id()), List.of(a.id()), false));
        assertDatabaseState(
                "23514",
                () -> jdbc.sql(
                                "INSERT INTO accounts(id,family_id,name,ownership_type) VALUES (:id,:f,'Senza titolare','PERSONAL')")
                        .param("id", UUID.randomUUID())
                        .param("f", f.family)
                        .update());
        assertDatabaseState(
                "23514",
                () -> jdbc.sql("DELETE FROM account_owners WHERE account_id=:id AND person_id=:p")
                        .param("id", joint.id())
                        .param("p", p.id())
                        .update());
        assertDatabaseState(
                "23514",
                () -> jdbc.sql("UPDATE accounts SET ownership_type='PERSONAL' WHERE id=:id")
                        .param("id", joint.id())
                        .update());
        for (String sql : List.of(
                "INSERT INTO account_owners(family_id,account_id,person_id) VALUES (:f,:a,:p)",
                "INSERT INTO group_persons(family_id,group_id,person_id) VALUES (:f,:g,:p)"))
            assertDatabaseState(
                    "23503",
                    () -> jdbc.sql(sql)
                            .param("f", f.family)
                            .params(
                                    sql.contains("account_owners")
                                            ? Map.of("a", a.id(), "p", foreign.id())
                                            : Map.of("g", group.id(), "p", foreign.id()))
                            .update());
        var otherAccount = account(other, "Esterno", OwnershipType.PERSONAL, foreign);
        assertDatabaseState(
                "23503",
                () -> jdbc.sql("INSERT INTO group_accounts(family_id,group_id,account_id) VALUES (:f,:g,:a)")
                        .param("f", f.family)
                        .param("g", group.id())
                        .param("a", otherAccount.id())
                        .update());
        assertDatabaseState(
                "23505",
                () -> jdbc.sql("INSERT INTO account_owners(family_id,account_id,person_id) VALUES (:f,:a,:p)")
                        .param("f", f.family)
                        .param("a", a.id())
                        .param("p", p.id())
                        .update());
        assertThat(service.account(f.family, joint.id()).ownerIds()).hasSize(2);
        // Il vincolo è differito: sostituire un titolare in due istruzioni è valido nella stessa transazione.
        tx(() -> {
            jdbc.sql("DELETE FROM account_owners WHERE account_id=:id")
                    .param("id", a.id())
                    .update();
            jdbc.sql("INSERT INTO account_owners(family_id,account_id,person_id) VALUES (:f,:a,:p)")
                    .param("f", f.family)
                    .param("a", a.id())
                    .param("p", q.id())
                    .update();
        });
        assertThat(service.account(f.family, a.id()).ownerIds()).containsExactly(q.id());
    }

    @Test
    void upgradeFromV1PreservesIdentityDataWithoutInventingPersonsOrAccounts() throws Exception {
        String schema = "upgrade_" + UUID.randomUUID().toString().replace("-", "");
        var old = Flyway.configure()
                .dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .target("1")
                .load();
        old.migrate();
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO " + schema + ".families(id,name) VALUES (:id,'Famiglia precedente')")
                .param("id", id)
                .update();
        UUID user = UUID.randomUUID();
        String hash = passwords.encode("synthetic-preserved-password");
        jdbc.sql("INSERT INTO " + schema + ".app_users(id,username,password_hash) VALUES (:id,'upgrade.user',:hash)")
                .param("id", user)
                .param("hash", hash)
                .update();
        jdbc.sql("INSERT INTO " + schema + ".family_memberships(user_id,family_id,role) VALUES (:u,:f,'MEMBER')")
                .param("u", user)
                .param("f", id)
                .update();
        var upgrade = Flyway.configure()
                .dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .load();
        assertThat(upgrade.migrate().migrationsExecuted).isEqualTo(12);
        upgrade.validate();
        assertThat(upgrade.migrate().migrationsExecuted).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM " + schema + ".merchant_categories WHERE family_id=:f")
                        .param("f", id)
                        .query(Long.class)
                        .single())
                .isEqualTo(26);
        assertThat(jdbc.sql("SELECT id FROM " + schema + ".families")
                        .query(UUID.class)
                        .single())
                .isEqualTo(id);
        assertThat(jdbc.sql("SELECT password_hash FROM " + schema + ".app_users WHERE id=:id")
                        .param("id", user)
                        .query(String.class)
                        .single())
                .isEqualTo(hash);
        assertThat(jdbc.sql("SELECT family_id FROM " + schema + ".family_memberships WHERE user_id=:id")
                        .param("id", user)
                        .query(UUID.class)
                        .single())
                .isEqualTo(id);
        for (String table :
                List.of("persons", "accounts", "account_owners", "account_groups", "group_persons", "group_accounts"))
            assertThat(jdbc.sql("SELECT count(*) FROM " + schema + "." + table)
                            .query(Long.class)
                            .single())
                    .isZero();
    }

    @Test
    void concurrentOwnerRemovalsCannotLeaveAJointAccountWithOneOwner() throws Exception {
        concurrentOwnerRemovals(java.sql.Connection.TRANSACTION_READ_COMMITTED, "23514");
        concurrentOwnerRemovals(java.sql.Connection.TRANSACTION_REPEATABLE_READ, "40001");
    }

    private void concurrentOwnerRemovals(int isolation, String expectedState) throws Exception {
        Fixture f = fixture();
        var p = person(f, "Uno");
        var q = person(f, "Due");
        var r = person(f, "Tre");
        var a = account(f, "Concorrenza", OwnershipType.JOINT, p, q, r);
        try (var first = dataSource.getConnection()) {
            first.setAutoCommit(false);
            try (var deletion =
                    first.prepareStatement("DELETE FROM account_owners WHERE account_id=? AND person_id=?")) {
                deletion.setObject(1, a.id());
                deletion.setObject(2, p.id());
                deletion.executeUpdate();
            }
            var snapshotReady = new java.util.concurrent.CountDownLatch(1);
            var second = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try (var connection = dataSource.getConnection()) {
                    connection.setTransactionIsolation(isolation);
                    connection.setAutoCommit(false);
                    try (var snapshot = connection.createStatement();
                            var result = snapshot.executeQuery("SELECT count(*) FROM account_owners")) {
                        result.next();
                        snapshotReady.countDown();
                    }
                    try (var deletion = connection.prepareStatement(
                            "DELETE FROM account_owners WHERE account_id=? AND person_id=?")) {
                        deletion.setQueryTimeout(10);
                        deletion.setObject(1, a.id());
                        deletion.setObject(2, q.id());
                        deletion.executeUpdate();
                    }
                    connection.commit();
                    return "committed";
                } catch (java.sql.SQLException ex) {
                    return ex.getSQLState();
                }
            });
            assertThat(snapshotReady.await(10, java.util.concurrent.TimeUnit.SECONDS))
                    .isTrue();
            first.commit();
            assertThat(second.get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(expectedState);
        }
        assertThat(service.account(f.family, a.id()).ownerIds()).containsExactlyInAnyOrder(q.id(), r.id());
    }

    private void assertDatabaseState(String expected, Runnable action) {
        Throwable failure = catchThrowable(() -> tx(action));
        assertThat(failure).isNotNull();
        while (failure.getCause() != null) failure = failure.getCause();
        assertThat(failure).isInstanceOf(java.sql.SQLException.class);
        assertThat(((java.sql.SQLException) failure).getSQLState()).isEqualTo(expected);
    }

    @Test
    void upgradeToFlatCategoriesPreservesAssignmentsRulesAndPreview() throws Exception {
        String schema = "legacy6_" + UUID.randomUUID().toString().replace("-", "");
        var previous = Flyway.configure()
                .dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .target("9")
                .load();
        previous.migrate();
        UUID family = UUID.randomUUID(),
                actor = UUID.randomUUID(),
                account = UUID.randomUUID(),
                person = UUID.randomUUID(),
                movement = UUID.randomUUID();
        try (var connection = java.sql.DriverManager.getConnection(
                DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())) {
            var local = JdbcClient.create(
                    new org.springframework.jdbc.datasource.SingleConnectionDataSource(connection, true));
            local.sql("SET search_path TO " + schema).update();
            assertThat(local.sql("SELECT checksum FROM flyway_schema_history WHERE version='6'")
                            .query(Integer.class)
                            .single())
                    .isEqualTo(977580091);
            connection.setAutoCommit(false);
            local.sql("INSERT INTO families(id,name) VALUES (:id,'Famiglia sintetica precedente')")
                    .param("id", family)
                    .update();
            local.sql("INSERT INTO app_users(id,username,password_hash) VALUES (:id,'legacy6.user',:hash)")
                    .param("id", actor)
                    .param("hash", passwords.encode("synthetic-only-password"))
                    .update();
            local.sql("INSERT INTO family_memberships(user_id,family_id,role) VALUES (:u,:f,'MEMBER')")
                    .param("u", actor)
                    .param("f", family)
                    .update();
            local.sql("INSERT INTO persons(id,family_id,name) VALUES (:id,:f,'Persona sintetica')")
                    .param("id", person)
                    .param("f", family)
                    .update();
            local.sql(
                            "INSERT INTO accounts(id,family_id,name,ownership_type) VALUES (:id,:f,'Conto sintetico','PERSONAL')")
                    .param("id", account)
                    .param("f", family)
                    .update();
            local.sql("INSERT INTO account_owners(family_id,account_id,person_id) VALUES (:f,:a,:p)")
                    .param("f", family)
                    .param("a", account)
                    .param("p", person)
                    .update();
            UUID category = local.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=101")
                    .param("f", family)
                    .query(UUID.class)
                    .single();
            UUID parent = local.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=100")
                    .param("f", family)
                    .query(UUID.class)
                    .single();
            local.sql("""
                    INSERT INTO movements(id,family_id,account_id,operation_date,description,amount,merchant_category_id,merchant_category_updated_at,merchant_category_updated_by)
                    VALUES (:id,:f,:a,DATE '2025-02-03','PAG.POS ESERCENTE SINTETICO',-12.34,:c,CURRENT_TIMESTAMP,:u)
                    """)
                    .param("id", movement)
                    .param("f", family)
                    .param("a", account)
                    .param("c", category)
                    .param("u", actor)
                    .update();
            UUID batch = UUID.randomUUID(), row = UUID.randomUUID();
            String payload = json.writeValueAsString(new it.musina.imports.ImportModels.ParsedRow(
                    1,
                    "Record sintetico 1",
                    it.musina.imports.ImportModels.RowStatus.VALID,
                    null,
                    null,
                    java.time.LocalDate.of(2025, 2, 3),
                    "PAG.POS ESERCENTE SINTETICO",
                    "-12.34",
                    "",
                    Map.of()));
            local.sql("""
                    INSERT INTO import_batches(id,family_id,account_id,created_by,importer_id,parser_version,file_sha256,original_content,status,valid_rows,info_rows,error_rows)
                    VALUES (:id,:f,:a,:u,'mps-qif-bank-v1','1',:hash,:bytes,'PREVIEW',1,0,0)
                    """)
                    .param("id", batch)
                    .param("f", family)
                    .param("a", account)
                    .param("u", actor)
                    .param("hash", "0".repeat(64))
                    .param(
                            "bytes",
                            "!Type:Bank\nD03/02/2025\nPPAG.POS ESERCENTE SINTETICO\nT-12,34\n^\n"
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                    .update();
            local.sql("""
                    INSERT INTO import_rows(id,family_id,account_id,batch_id,source_position,payload,category_id,category_manual,category_updated_by)
                    VALUES (:id,:f,:a,:b,1,CAST(:payload AS jsonb),:c,true,:u)
                    """)
                    .param("id", row)
                    .param("f", family)
                    .param("a", account)
                    .param("b", batch)
                    .param("payload", payload)
                    .param("c", category)
                    .param("u", actor)
                    .update();
            local.sql(
                            "INSERT INTO merchant_category_rules(family_id,merchant_key,category_id,updated_by) VALUES (:f,'ESERCENTE SINTETICO',:c,:u)")
                    .param("f", family)
                    .param("c", category)
                    .param("u", actor)
                    .update();
            connection.commit();
            connection.setAutoCommit(true);
            var upgrade = Flyway.configure()
                    .dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
                    .schemas(schema)
                    .defaultSchema(schema)
                    .load();
            assertThat(upgrade.migrate().migrationsExecuted).isEqualTo(4);
            upgrade.validate();
            assertThat(upgrade.migrate().migrationsExecuted).isZero();
            assertThat(local.sql("SELECT checksum FROM flyway_schema_history WHERE version='6'")
                            .query(Integer.class)
                            .single())
                    .isEqualTo(977580091);
            assertThat(local.sql("SELECT merchant_category_id FROM movements WHERE id=:id")
                            .param("id", movement)
                            .query(UUID.class)
                            .single())
                    .isEqualTo(parent);
            assertThat(local.sql("SELECT amount::text FROM movements WHERE id=:id")
                            .param("id", movement)
                            .query(String.class)
                            .single())
                    .isEqualTo("-12.34");
            assertThat(local.sql("SELECT name FROM merchant_categories WHERE id=:id")
                            .param("id", parent)
                            .query(String.class)
                            .single())
                    .isEqualTo("Alimentari");
            assertThat(local.sql("SELECT parent_id IS NULL AND NOT archived FROM merchant_categories WHERE id=:id")
                            .param("id", parent)
                            .query(Boolean.class)
                            .single())
                    .isTrue();
            assertThat(local.sql("SELECT count(*) FROM merchant_categories WHERE family_id=:f")
                            .param("f", family)
                            .query(Long.class)
                            .single())
                    .isEqualTo(26);
            assertThat(local.sql("SELECT category_id FROM merchant_category_rules WHERE family_id=:f")
                            .param("f", family)
                            .query(UUID.class)
                            .single())
                    .isEqualTo(parent);
            assertThat(local.sql("SELECT category_id FROM import_rows WHERE id=:id AND category_manual")
                            .param("id", row)
                            .query(UUID.class)
                            .single())
                    .isEqualTo(parent);
            assertThat(json.readTree(local.sql("SELECT payload::text FROM import_rows WHERE id=:id")
                            .param("id", row)
                            .query(String.class)
                            .single()))
                    .isEqualTo(json.readTree(payload));
            UUID nextFamily = UUID.randomUUID();
            local.sql("INSERT INTO families(id,name) VALUES (:id,'Nuova famiglia sintetica')")
                    .param("id", nextFamily)
                    .update();
            assertThat(local.sql("SELECT count(*) FROM merchant_categories WHERE family_id=:f")
                            .param("f", nextFamily)
                            .query(Long.class)
                            .single())
                    .isEqualTo(26);
        }
    }

    private void tx(Runnable action) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> action.run());
    }

    private Fixture fixture() {
        UUID family = UUID.randomUUID();
        String username = "accounts." + UUID.randomUUID();
        identity.createFamily(family, "Famiglia sintetica");
        identity.createUser(
                UUID.randomUUID(), username, passwords.encode("synthetic-accounts-password"), family, "MEMBER");
        return new Fixture(family, username);
    }

    private record Fixture(UUID family, String username) {}

    private PersonView person(Fixture f, String name) {
        return service.savePerson(f.family, null, new PersonInput(name, false));
    }

    private AccountView account(Fixture f, String name, OwnershipType type, PersonView... persons) {
        return service.saveAccount(
                f.family,
                null,
                new AccountInput(
                        name, type, Arrays.stream(persons).map(PersonView::id).toList(), false));
    }

    private List<UUID> ids(List<AccountView> values) {
        return values.stream().map(AccountView::id).toList();
    }

    private JsonNode created(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json.readTree(response.body());
    }

    private Browser loggedIn(Fixture f) throws Exception {
        Browser browser = new Browser();
        var csrf = json.readTree(browser.get("/api/auth/csrf").body());
        var login = browser.request("/api/auth/login")
                .header(csrf.get("headerName").asText(), csrf.get("token").asText())
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "username=" + f.username + "&password=synthetic-accounts-password"))
                .build();
        assertThat(browser.client
                        .send(login, HttpResponse.BodyHandlers.ofString())
                        .statusCode())
                .isEqualTo(204);
        return browser;
    }

    private class Browser {
        final HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .build();

        HttpRequest.Builder request(String path) {
            return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .timeout(Duration.ofSeconds(20));
        }

        HttpResponse<String> get(String path) throws Exception {
            return client.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> send(String method, String path, Object body, boolean csrf) throws Exception {
            var request = request(path).header("Content-Type", "application/json");
            if (csrf) {
                JsonNode token = json.readTree(get("/api/auth/csrf").body());
                request.header(
                        token.get("headerName").asText(), token.get("token").asText());
            }
            return client.send(
                    request.method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }
}
