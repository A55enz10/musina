package it.musina.imports;

import static it.musina.imports.ImportModels.*;
import static org.assertj.core.api.Assertions.*;

import it.musina.accounts.AccountModels.*;
import it.musina.accounts.AccountService;
import it.musina.identity.IdentityRepository;
import java.io.ByteArrayOutputStream;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.*;

@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.config.import=",
            "server.address=127.0.0.1",
            "MUSINA_BOOTSTRAP_USERNAME=imports.bootstrap",
            "MUSINA_BOOTSTRAP_PASSWORD=synthetic-bootstrap-password",
            "MUSINA_BOOTSTRAP_FAMILY=Famiglia sintetica"
        })
class ImportIntegrationTest {
    @Container
    static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.7")
            .withDatabaseName("musina_imports_test")
            .withUsername("musina_test")
            .withPassword("synthetic-test-only-password")
            .withLabel("it.musina.purpose", "import-tests");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", DATABASE::getJdbcUrl);
        properties.add("spring.datasource.username", DATABASE::getUsername);
        properties.add("spring.datasource.password", DATABASE::getPassword);
    }

    @LocalServerPort
    int port;

    @Autowired
    ImportService service;

    @Autowired
    MerchantResolver merchantResolver;

    @Autowired
    PreviewCategorizationService previews;

    @Autowired
    it.musina.movements.MovementQueryService movementQueries;

    @Autowired
    it.musina.movements.MovementCategorizationService movementCategories;

    @Autowired
    it.musina.summaries.SummaryService summaries;

    @Autowired
    AccountService accounts;

    @Autowired
    IdentityRepository identity;

    @Autowired
    PasswordEncoder passwords;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcClient jdbc;

    @Test
    void realHttpPreviewConfirmationRetryOriginalAndSessionPersistence() throws Exception {
        Fixture f = fixture();
        Browser browser = loggedIn(f);
        byte[] bytes = SyntheticStatements.qif("03/02/2025", "-10,30", "-10,30");
        var upload = browser.upload(f.account, "mps-qif-bank-v1", bytes, true);
        assertThat(upload.statusCode()).as(upload.body()).isEqualTo(201);
        JsonNode batch = json.readTree(upload.body());
        UUID id = UUID.fromString(batch.get("id").asText());
        assertThat(batch.get("validRows").asInt()).isEqualTo(2);
        assertThat(page(f, DateKind.OPERATION).total()).isZero();
        assertThat(service.original(f.family, id).bytes()).isEqualTo(bytes);
        assertThat(browser.get("/api/imports/" + id + "/original")
                        .headers()
                        .firstValue("content-disposition")
                        .orElse(""))
                .contains("attachment", "estratto-");
        var confirm = browser.send(
                "POST", "/api/imports/" + id + "/confirm", Map.of("version", 1, "accountConfirmed", true), true);
        assertThat(confirm.statusCode()).as(confirm.body()).isEqualTo(200);
        assertThat(page(f, DateKind.OPERATION).items()).hasSize(2);
        assertThat(page(f, DateKind.OPERATION).items().stream().map(MovementView::amount))
                .containsExactly("-10.30", "-10.30");
        assertThat(json.readTree(browser.upload(f.account, "mps-qif-bank-v1", bytes, true)
                                .body())
                        .get("id")
                        .asText())
                .isEqualTo(id.toString());
        assertThat(browser.send(
                                "POST",
                                "/api/imports/" + id + "/confirm",
                                Map.of("version", 1, "accountConfirmed", true),
                                true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(page(f, DateKind.OPERATION).total()).isEqualTo(2);
        Browser fresh = loggedIn(f);
        assertThat(fresh.get("/api/imports/" + id).statusCode()).isEqualTo(200);
        assertThat(json.readTree(fresh.get("/api/accounts/" + f.account + "/movements?dateKind=OPERATION")
                                .body())
                        .get("total")
                        .asInt())
                .isEqualTo(2);
        assertThat(fresh.get("/api/openapi").body())
                .contains("/api/importers", "/api/imports/{id}/confirm", "multipart/form-data");
    }

    @Test
    void invalidRowBlocksAllMovementsAndCorrectedFileCanBeConfirmed() {
        Fixture f = fixture();
        var invalid = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-account-xlsx-v1",
                SyntheticStatements.xlsx(true, LocalDate.of(2025, 2, 3), "10.00", "-5.001"));
        assertThat(invalid.validRows()).isEqualTo(1);
        assertThat(invalid.errorRows()).isEqualTo(1);
        assertThatThrownBy(() -> service.confirm(f.family, invalid.id(), new ConfirmInput(1, true)))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThat(page(f, DateKind.BOOKING).total()).isZero();
        var corrected = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-account-xlsx-v1",
                SyntheticStatements.xlsx(true, LocalDate.of(2025, 2, 3), "10.00", "-5.00"));
        service.confirm(f.family, corrected.id(), new ConfirmInput(1, true));
        assertThat(page(f, DateKind.BOOKING).total()).isEqualTo(2);
        assertThat(page(f, DateKind.OPERATION).total()).isZero();
        assertThat(page(f, DateKind.OPERATION).missingDate()).isEqualTo(2);
        assertThat(movementQueries
                        .movements(
                                f.family,
                                f.account,
                                DateKind.VALUE,
                                LocalDate.of(2025, 2, 2),
                                LocalDate.of(2025, 2, 2),
                                corrected.id(),
                                0,
                                1)
                        .items())
                .hasSize(1);
        assertThat(movementQueries
                        .movements(
                                f.family,
                                f.account,
                                DateKind.BOOKING,
                                LocalDate.of(2025, 2, 2),
                                LocalDate.of(2025, 2, 2),
                                corrected.id(),
                                0,
                                50)
                        .total())
                .isZero();
    }

    @Test
    void overlapOtherLayoutStalePreviewAndMissingAccountConfirmationAreRejected() {
        Fixture f = fixture();
        var first = service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/02/2025", "1,00"));
        assertThatThrownBy(() -> service.confirm(f.family, first.id(), new ConfirmInput(1, false)))
                .isInstanceOf(ImportFailure.class);
        assertThatThrownBy(() -> service.confirm(f.family, first.id(), new ConfirmInput(99, true)))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        service.confirm(f.family, first.id(), new ConfirmInput(1, true));
        var overlap = service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/02/2025", "2,00"));
        assertThatThrownBy(() -> service.confirm(f.family, overlap.id(), new ConfirmInput(1, true)))
                .hasMessageContaining("Sovrapposizione");
        var different = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-account-xlsx-v1",
                SyntheticStatements.xlsx(true, LocalDate.of(2025, 5, 3), "4.00"));
        assertThatThrownBy(() -> service.confirm(f.family, different.id(), new ConfirmInput(1, true)))
                .hasMessageContaining("tracciato diverso");
        var disjoint = service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/03/2025", "3,00"));
        service.confirm(f.family, disjoint.id(), new ConfirmInput(1, true));
        assertThat(page(f, DateKind.OPERATION).total()).isEqualTo(2);
        assertThat(movementQueries
                        .movements(f.family, f.account, DateKind.OPERATION, null, null, first.id(), 0, 50)
                        .total())
                .isEqualTo(1);
    }

    @Test
    void concurrentConfirmationCreatesOneSetAndDeletionRemovesOriginalAndAllowsReupload() throws Exception {
        Fixture f = fixture();
        byte[] bytes = SyntheticStatements.qif("03/02/2025", "1,00", "1,00");
        var preview = service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes);
        var one =
                CompletableFuture.supplyAsync(() -> service.confirm(f.family, preview.id(), new ConfirmInput(1, true)));
        var two =
                CompletableFuture.supplyAsync(() -> service.confirm(f.family, preview.id(), new ConfirmInput(1, true)));
        assertThat(one.get(20, java.util.concurrent.TimeUnit.SECONDS).status()).isEqualTo("CONFIRMED");
        assertThat(two.get(20, java.util.concurrent.TimeUnit.SECONDS).id()).isEqualTo(preview.id());
        assertThat(page(f, DateKind.OPERATION).total()).isEqualTo(2);
        service.delete(f.family, preview.id());
        assertThat(page(f, DateKind.OPERATION).total()).isZero();
        assertThat(service.list(f.family, f.account)).isEmpty();
        assertThatThrownBy(() -> service.original(f.family, preview.id()))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThatThrownBy(() -> service.confirm(f.family, preview.id(), new ConfirmInput(1, true)))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        var again = service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes);
        assertThat(again.id()).isNotEqualTo(preview.id());
        assertThat(jdbc.sql("SELECT count(*) FROM import_rows WHERE family_id=:f")
                        .param("f", f.family)
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
    }

    @Test
    void everyEndpointIsAuthenticatedAndFamilyScopedAndAllWritesRequireCsrf() throws Exception {
        Fixture own = fixture(), other = fixture();
        Browser member = loggedIn(own), anon = new Browser();
        var bytes = SyntheticStatements.qif("03/02/2025", "1,00");
        var foreign = service.upload(other.family, other.account, other.user, "mps-qif-bank-v1", bytes);
        var ownBatch = service.upload(own.family, own.account, own.user, "mps-qif-bank-v1", bytes);
        for (String path : List.of(
                "/api/importers",
                "/api/imports",
                "/api/imports/" + foreign.id(),
                "/api/imports/" + foreign.id() + "/original",
                "/api/accounts/" + other.account + "/movements"))
            assertThat(anon.get(path).statusCode()).as(path).isEqualTo(401);
        for (String path : List.of(
                "/api/imports?accountId=" + other.account,
                "/api/imports/" + foreign.id(),
                "/api/imports/" + foreign.id() + "/original",
                "/api/accounts/" + other.account + "/movements"))
            assertThat(member.get(path).statusCode()).as(path).isEqualTo(404);
        assertThat(json.readTree(member.get("/api/imports").body()).size()).isEqualTo(1);
        assertThat(member.get("/api/importers").statusCode()).isEqualTo(200);
        assertThat(member.upload(own.account, "mps-qif-bank-v1", bytes, false).statusCode())
                .isEqualTo(403);
        assertThat(anon.upload(own.account, "mps-qif-bank-v1", bytes, true).statusCode())
                .isEqualTo(401);
        assertThat(member.upload(other.account, "mps-qif-bank-v1", bytes, true).statusCode())
                .isEqualTo(404);
        for (String method : List.of("POST", "DELETE")) {
            String ownPath = "/api/imports/" + ownBatch.id() + (method.equals("POST") ? "/confirm" : "");
            String foreignPath = "/api/imports/" + foreign.id() + (method.equals("POST") ? "/confirm" : "");
            var body = Map.of("version", 1, "accountConfirmed", true);
            assertThat(member.send(method, ownPath, body, false).statusCode()).isEqualTo(403);
            assertThat(anon.send(method, ownPath, body, true).statusCode()).isEqualTo(401);
            assertThat(member.send(method, foreignPath, body, true).statusCode())
                    .isEqualTo(404);
        }
        assertThat(member.get("/api/accounts/" + own.account + "/movements?importId=" + foreign.id())
                        .statusCode())
                .isEqualTo(404);
        assertThat(member.send("POST", "/api/imports/" + ownBatch.id() + "/confirm", Map.of("version", 1), true)
                        .statusCode())
                .isEqualTo(400);
        assertThat(member.get("/api/accounts/" + own.account + "/movements?size=1000")
                        .statusCode())
                .isEqualTo(400);
        assertThat(member.get("/api/admin/users").statusCode()).isEqualTo(403);
    }

    @Test
    void archivedAccountsKeepImportsReadableButRejectNewUploadsAndConfirmations() {
        Fixture f = fixture();
        var preview = service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/02/2025", "1,00"));
        var original = accounts.account(f.family, f.account);
        accounts.saveAccount(
                f.family,
                f.account,
                new AccountInput(original.name(), original.ownershipType(), original.ownerIds(), true));
        assertThat(service.batch(f.family, preview.id()).id()).isEqualTo(preview.id());
        assertThatThrownBy(() -> service.confirm(f.family, preview.id(), new ConfirmInput(1, true)))
                .hasMessageContaining("archiviato");
        assertThatThrownBy(() -> service.upload(
                        f.family, f.account, f.user, "mps-qif-bank-v1", SyntheticStatements.qif("04/02/2025", "1,00")))
                .hasMessageContaining("archiviato");
        service.delete(f.family, preview.id());
        assertThat(service.list(f.family, f.account)).isEmpty();
    }

    private MovementPage page(Fixture f, DateKind kind) {
        return movementQueries.movements(f.family, f.account, kind, null, null, null, 0, 50);
    }

    @Test
    void databaseFailureHalfwayThroughConfirmationRollsBackTheWholeBatch() {
        Fixture f = fixture();
        var preview = service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/02/2025", "1,00", "2,00"));
        jdbc.sql(
                        "CREATE FUNCTION reject_test_import() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.account_id='"
                                + f.account
                                + "'::uuid AND NEW.amount=2 THEN RAISE EXCEPTION 'synthetic failure'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER reject_test_import BEFORE INSERT ON movements FOR EACH ROW EXECUTE FUNCTION reject_test_import()")
                .update();
        try {
            assertThatThrownBy(() -> service.confirm(f.family, preview.id(), new ConfirmInput(1, true)))
                    .isInstanceOf(RuntimeException.class);
            assertThat(page(f, DateKind.OPERATION).total()).isZero();
            assertThat(service.batch(f.family, preview.id()).status()).isEqualTo("PREVIEW");
            assertThat(jdbc.sql("SELECT count(*) FROM movement_sources WHERE family_id=:f")
                            .param("f", f.family)
                            .query(Long.class)
                            .single())
                    .isZero();
        } finally {
            jdbc.sql("DROP TRIGGER reject_test_import ON movements").update();
            jdbc.sql("DROP FUNCTION reject_test_import()").update();
        }
        service.confirm(f.family, preview.id(), new ConfirmInput(1, true));
        assertThat(page(f, DateKind.OPERATION).total()).isEqualTo(2);
    }

    private UUID systemCategory(Fixture f, String key) {
        return jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND system_key=:k")
                .param("f", f.family)
                .param("k", key)
                .query(UUID.class)
                .single();
    }

    private UUID catalogCategory(Fixture f, int order) {
        return jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=:o")
                .param("f", f.family)
                .param("o", order)
                .query(UUID.class)
                .single();
    }

    private AccountActivityItem movementLike(Fixture f, UUID account, String fragment) {
        return movementQueries.activity(f.family, account, MovementDirection.ALL, 0, 50).items().stream()
                .filter(item -> item.description().contains(fragment))
                .findFirst()
                .orElseThrow();
    }

    private static byte[] qif(String... descriptionsAndAmounts) {
        var text = new StringBuilder("!Type:Bank\n");
        for (int i = 0; i < descriptionsAndAmounts.length; i += 2)
            text.append("D03/02/2025\nP")
                    .append(descriptionsAndAmounts[i])
                    .append("\nT")
                    .append(descriptionsAndAmounts[i + 1])
                    .append("\n^\n");
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void systemCategoriesGroupCardTaxesWithRecognizedTaxesAndCannotBeRemoved() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser member = loggedIn(f), foreign = loggedIn(other);
        UUID tax = systemCategory(f, "TAX");
        var batch = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                qif("PAGAMENTO F24 DELEGA SINTETICA", "-50,00", "PAG.POS CARTOLERIA SINTETICA", "-20,00"));
        var rows = previews.rowCategories(f.family, batch.id());
        assertThat(rows.getFirst().categoryId()).isEqualTo(tax);
        assertThat(rows.getFirst().categoryName()).isEqualTo("Imposte e tributi");
        assertThat(rows.getFirst().automatic()).isTrue();
        assertThat(rows.get(1).refinementRequired()).isTrue();
        assertThat(rows.get(1).categoryId()).isNull();
        // L'imposta pagata con carta si assegna alla stessa categoria di sistema.
        previews.categorizeRow(
                f.family,
                batch.id(),
                rows.get(1).position(),
                f.user,
                new MerchantCategoryAssignment(rows.get(1).version(), tax));
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true, true));
        var summary = summaries.account(f.family, f.account, null, null, null);
        assertThat(summary.merchantCategorySlices())
                .extracting(it.musina.summaries.SummaryService.MerchantSlice::label)
                .containsExactly("Imposte e tributi");
        assertThat(summary.merchantCategorySlices().getFirst().amount()).isEqualTo("70.00");
        assertThat(summary.merchantCategorySlices().getFirst().weight()).isEqualTo(1_000_000);
        assertThat(movementQueries
                        .activity(
                                f.family,
                                f.account,
                                MovementDirection.OUTGOING,
                                0,
                                50,
                                DateKind.OPERATION,
                                summary.from(),
                                summary.to(),
                                null,
                                tax,
                                false)
                        .total())
                .isEqualTo(2);
        var catalog = json.readTree(member.get("/api/merchant-categories").body());
        assertThat(java.util.stream.StreamSupport.stream(catalog.spliterator(), false)
                        .filter(item -> item.get("id").asText().equals(tax.toString()))
                        .findFirst()
                        .orElseThrow()
                        .get("systemKey")
                        .asText())
                .isEqualTo("TAX");
        assertThat(member.send("DELETE", "/api/merchant-categories/" + tax, Map.of(), true)
                        .statusCode())
                .isEqualTo(409);
        assertThat(foreign.send("DELETE", "/api/merchant-categories/" + tax, Map.of(), true)
                        .statusCode())
                .isEqualTo(404);
        assertThat(jdbc.sql("SELECT NOT archived FROM merchant_categories WHERE id=:id")
                        .param("id", tax)
                        .query(Boolean.class)
                        .single())
                .isTrue();
    }

    @Test
    void keywordRulesApplyToWholeFamilyPreviewsAndFutureImportsWithoutTouchingManualChoices() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser member = loggedIn(f), foreign = loggedIn(other), anonymous = new Browser();
        UUID restaurant = catalogCategory(f, 200), home = catalogCategory(f, 300);
        var person = accounts.savePerson(f.family, null, new PersonInput("Seconda persona sintetica", false));
        UUID second = accounts.saveAccount(
                        f.family,
                        null,
                        new AccountInput(
                                "Secondo conto sintetico", OwnershipType.PERSONAL, List.of(person.id()), false))
                .id();
        var first = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                qif(
                        "PAG.POS MASTERCARD ESERCENTE : DOLCI SINTETICI IMP.IN DIV.ORIG -12.50 N.CARTA",
                        "-12,50",
                        "PAG.POS ESERCENTE : DOLCI SINTETICI LOC.SECONDA",
                        "-8,00",
                        "PAG.POS DOLCI SINTETICI CENTRO",
                        "-5,00",
                        "ADDEBITO SEPA DOLCI SINTETICI ABBONAMENTO",
                        "-3,00"));
        service.confirm(f.family, first.id(), new ConfirmInput(1, true));
        var secondBatch = service.upload(
                f.family, second, f.user, "mps-qif-bank-v1", qif("PAG.POS DOLCI SINTETICI ALTRO CONTO", "-4,00"));
        service.confirm(f.family, secondBatch.id(), new ConfirmInput(1, true));
        var preview = service.upload(
                f.family, second, f.user, "mps-qif-bank-v1", qif("PAG.POS DOLCI SINTETICI ANTEPRIMA", "-6,00"));
        var manual = movementLike(f, f.account, "CENTRO");
        movementCategories.categorize(
                f.family,
                f.account,
                manual.id(),
                f.user,
                new MerchantCategoryAssignment(manual.merchantCategoryVersion(), home));
        var current = movementLike(f, f.account, "MASTERCARD");
        String path = "/api/accounts/" + f.account + "/movements/" + current.id();
        // Voci non manuali di tutta la famiglia: tre nel primo conto, una nel secondo e una in anteprima.
        assertThat(json.readTree(member.get(path + "/similar?keywords=dolci%20sintetici")
                                .body())
                        .get("count")
                        .asInt())
                .isEqualTo(5);
        assertThat(json.readTree(member.get(path + "/similar?keywords=assente").body())
                        .get("count")
                        .asInt())
                .isZero();
        assertThat(member.send(
                                "PUT",
                                path + "/merchant-category",
                                Map.of(
                                        "version",
                                        current.merchantCategoryVersion(),
                                        "categoryId",
                                        restaurant,
                                        "keywords",
                                        "parola assente"),
                                true)
                        .statusCode())
                .isEqualTo(409);
        assertThat(member.send(
                                "PUT",
                                path + "/merchant-category",
                                Map.of(
                                        "version",
                                        current.merchantCategoryVersion(),
                                        "categoryId",
                                        restaurant,
                                        "keywords",
                                        "Dolci sintetici"),
                                true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(movementLike(f, f.account, "MASTERCARD").categoryAutomatic()).isFalse();
        for (String fragment : List.of("MASTERCARD", "SECONDA", "ABBONAMENTO")) {
            var item = movementLike(f, f.account, fragment);
            assertThat(item.merchantCategoryId()).as(fragment).isEqualTo(restaurant);
        }
        assertThat(movementLike(f, f.account, "SECONDA").categoryAutomatic()).isTrue();
        assertThat(movementLike(f, f.account, "ABBONAMENTO").categoryAutomatic())
                .isTrue();
        assertThat(movementLike(f, f.account, "CENTRO").merchantCategoryId()).isEqualTo(home);
        assertThat(movementLike(f, f.account, "CENTRO").categoryAutomatic()).isFalse();
        assertThat(movementLike(f, second, "ALTRO CONTO").merchantCategoryId()).isEqualTo(restaurant);
        assertThat(previews.rowCategories(f.family, preview.id()).getFirst().categoryId())
                .isEqualTo(restaurant);
        var future = service.upload(
                f.family, second, f.user, "mps-qif-bank-v1", qif("PAG.POS DOLCI SINTETICI FUTURO", "-7,00"));
        assertThat(previews.rowCategories(f.family, future.id()).getFirst().categoryId())
                .isEqualTo(restaurant);
        var rules = json.readTree(member.get("/api/merchant-keyword-rules").body());
        assertThat(rules.size()).isEqualTo(1);
        assertThat(rules.get(0).get("keywords").asText()).isEqualTo("DOLCI SINTETICI");
        assertThat(rules.get(0).get("categoryName").asText()).isEqualTo("Ristorazione");
        assertThat(json.readTree(foreign.get("/api/merchant-keyword-rules").body())
                        .size())
                .isZero();
        assertThat(anonymous.get("/api/merchant-keyword-rules").statusCode()).isEqualTo(401);
        String rule = "/api/merchant-keyword-rules?keywords=sintetici%20dolci";
        assertThat(member.send("DELETE", rule, Map.of(), false).statusCode()).isEqualTo(403);
        assertThat(foreign.send("DELETE", rule, Map.of(), true).statusCode()).isEqualTo(404);
        assertThat(member.send("DELETE", rule, Map.of(), true).statusCode()).isEqualTo(204);
        // Senza regola le voci automatiche tornano al riconoscimento; le scelte manuali restano.
        assertThat(movementLike(f, f.account, "MASTERCARD").merchantCategoryId())
                .isEqualTo(restaurant);
        assertThat(movementLike(f, f.account, "SECONDA").merchantCategoryId()).isNull();
        assertThat(movementLike(f, f.account, "ABBONAMENTO").merchantCategoryName())
                .isEqualTo("Addebiti SEPA");
        assertThat(movementLike(f, f.account, "CENTRO").merchantCategoryId()).isEqualTo(home);
        assertThat(movementLike(f, second, "ALTRO CONTO").merchantCategoryId()).isNull();
        assertThat(previews.rowCategories(f.family, preview.id()).getFirst().categoryId())
                .isNull();
        // Regola creata dalla gestione: vale anche per un addebito SEPA.
        assertThat(member.send(
                                "PUT",
                                "/api/merchant-keyword-rules",
                                Map.of("keywords", "abbonamento", "categoryId", home),
                                false)
                        .statusCode())
                .isEqualTo(403);
        assertThat(member.send(
                                "PUT",
                                "/api/merchant-keyword-rules",
                                Map.of("keywords", "abbonamento", "categoryId", catalogCategory(other, 300)),
                                true)
                        .statusCode())
                .isEqualTo(404);
        assertThat(member.send(
                                "PUT",
                                "/api/merchant-keyword-rules",
                                Map.of("keywords", "abbonamento", "categoryId", home),
                                true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(movementLike(f, f.account, "ABBONAMENTO").merchantCategoryId())
                .isEqualTo(home);
        assertThat(movementLike(f, f.account, "ABBONAMENTO").categoryAutomatic())
                .isTrue();
        assertThat(service.original(f.family, first.id()).bytes()).isNotEmpty();
    }

    @Autowired
    ClassificationBackfill backfill;

    @Test
    void backfillCompletesLegacyMovementsOnceAndPreservesManualChoices() {
        Fixture f = fixture();
        UUID home = catalogCategory(f, 300);
        var batch = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                qif("ADDEBITO SEPA CREDITORE SINTETICO", "-30,00", "PAG.POS ESERCENTE ALFA", "-10,00"));
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        // Stato precedente a V12: nessuna classificazione salvata, categoria di base calcolata solo in lettura.
        jdbc.sql("""
                UPDATE movements SET classification_version=NULL,source_cause=NULL,auto_operation_type=NULL,
                    refinement_required=false,merchant_category_id=NULL,merchant_category_updated_at=NULL,
                    merchant_category_updated_by=NULL,category_automatic=false
                WHERE family_id=:f
                """).param("f", f.family).update();
        jdbc.sql("""
                UPDATE movements SET merchant_category_id=:c,merchant_category_updated_at=CURRENT_TIMESTAMP,
                    merchant_category_updated_by=:u WHERE family_id=:f AND description LIKE 'PAG.POS%'
                """).param("c", home).param("u", f.user).param("f", f.family).update();
        backfill.backfill(f.family);
        var sepa = movementLike(f, f.account, "SEPA");
        assertThat(sepa.merchantCategoryName()).isEqualTo("Addebiti SEPA");
        assertThat(sepa.categoryAutomatic()).isTrue();
        assertThat(sepa.operationType()).isEqualTo(BankOperationType.SEPA);
        var pos = movementLike(f, f.account, "ALFA");
        assertThat(pos.merchantCategoryId()).isEqualTo(home);
        assertThat(pos.categoryAutomatic()).isFalse();
        assertThat(pos.refinementRequired()).isTrue();
        assertThat(jdbc.sql("SELECT count(*) FROM movements WHERE family_id=:f AND classification_version=:v")
                        .param("f", f.family)
                        .param("v", BankCategoryPolicy.VERSION)
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
        backfill.backfill(f.family);
        assertThat(movementLike(f, f.account, "SEPA").merchantCategoryVersion())
                .isEqualTo(sepa.merchantCategoryVersion());
    }

    @Test
    void explicitReclassifyRestoresAutomaticCategoriesOnlyForOwnFamily() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser member = loggedIn(f), foreign = loggedIn(other), anonymous = new Browser();
        UUID home = catalogCategory(f, 300), food = catalogCategory(f, 100);
        var batch = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                qif("ADDEBITO SEPA CREDITORE SINTETICO", "-30,00", "PRELIEVO SINTETICO", "-50,00"));
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        var withdrawal = movementLike(f, f.account, "PRELIEVO");
        movementCategories.categorize(
                f.family,
                f.account,
                withdrawal.id(),
                f.user,
                new MerchantCategoryAssignment(withdrawal.merchantCategoryVersion(), food));
        // Categoria automatica alterata fuori dalle regole: il ricalcolo la riporta a quella di sistema.
        jdbc.sql("UPDATE movements SET merchant_category_id=:c WHERE family_id=:f AND description LIKE 'ADDEBITO%'")
                .param("c", home)
                .param("f", f.family)
                .update();
        String path = "/api/merchant-categories/reclassify";
        assertThat(anonymous.send("POST", path, Map.of(), true).statusCode()).isEqualTo(401);
        assertThat(member.send("POST", path, Map.of(), false).statusCode()).isEqualTo(403);
        assertThat(foreign.send("POST", path, Map.of(), true).statusCode()).isEqualTo(204);
        assertThat(movementLike(f, f.account, "ADDEBITO").merchantCategoryId()).isEqualTo(home);
        assertThat(member.send("POST", path, Map.of(), true).statusCode()).isEqualTo(204);
        assertThat(movementLike(f, f.account, "ADDEBITO").merchantCategoryName())
                .isEqualTo("Addebiti SEPA");
        assertThat(movementLike(f, f.account, "PRELIEVO").merchantCategoryId()).isEqualTo(food);
        assertThat(movementLike(f, f.account, "PRELIEVO").categoryAutomatic()).isFalse();
    }

    @Autowired
    it.musina.reports.ReportService reports;

    @Test
    void reportAppliesApprovedFormulasRefundsTransfersAndDrillDown() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser member = loggedIn(f), foreign = loggedIn(other), anonymous = new Browser();
        var batch = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                qif(
                        "ACCREDITO STIPENDIO SINTETICO",
                        "3000,00",
                        "BONIFICO DISINVESTIMENTO SINTETICO",
                        "500,00",
                        "PAG.POS SUPERMERCATO SINTETICO",
                        "-1000,00",
                        "PAG.POS STORNO SUPERMERCATO SINTETICO",
                        "30,00",
                        "ADDEBITO RATA MUTUO SINTETICO",
                        "-800,00",
                        "BONIFICO VERSAMENTO PAC SINTETICO",
                        "-200,00",
                        "GIROCONTO SINTETICO",
                        "-150,00",
                        "PAG.POS NEGOZIO IGNOTO SINTETICO",
                        "-40,00"));
        var rows = previews.rowCategories(f.family, batch.id());
        previews.categorizeRow(
                f.family,
                batch.id(),
                rows.get(1).position(),
                f.user,
                new MerchantCategoryAssignment(rows.get(1).version(), systemCategory(f, "OTHER_INCOME")));
        previews.categorizeRow(
                f.family,
                batch.id(),
                rows.get(5).position(),
                f.user,
                new MerchantCategoryAssignment(rows.get(5).version(), systemCategory(f, "INVESTMENT")));
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        var report = reports.report(f.family, "accounts", f.account, null, null, null);
        // Esempio approvato di DOMAIN.md esteso: stipendio, disinvestimento, consumi al netto del rimborso, mutuo e
        // PAC.
        assertThat(report.earnings()).isEqualTo("3000.00");
        assertThat(report.otherIncome()).isEqualTo("500.00");
        assertThat(report.income()).isEqualTo("3500.00");
        assertThat(report.consumption()).isEqualTo("970.00");
        assertThat(report.otherOutflow()).isEqualTo("1000.00");
        assertThat(report.expenses()).isEqualTo("1970.00");
        assertThat(report.difference()).isEqualTo("1530.00");
        assertThat(report.transfers())
                .isEqualTo(new it.musina.reports.ReportService.Flow("0.00", "150.00", "-150.00", 1));
        assertThat(report.unclear()).isEqualTo(new it.musina.reports.ReportService.Flow("0.00", "40.00", "-40.00", 1));
        assertThat(report.cashNet()).isEqualTo("1340.00");
        assertThat(report.balanced()).isTrue();
        assertThat(report.movementCount()).isEqualTo(8);
        assertThat(report.consumptionLines())
                .extracting(line -> line.label() + "=" + line.amount() + "/" + line.weight())
                .containsExactly("Alimentari=970.00/1000000");
        assertThat(report.otherOutflowLines())
                .extracting(line -> line.label() + "=" + line.amount())
                .containsExactly("Rate e finanziamenti=800.00", "Investimenti / Versamenti PAC=200.00");
        assertThat(report.previousConsumption()).isEqualTo("0.00");
        assertThat(report.previousIncome()).isEqualTo("0.00");
        assertThat(report.previousExpenses()).isEqualTo("0.00");
        // Uscite unificate per il grafico: consumi, mutuo e PAC con pesi sul totale delle uscite (1970).
        assertThat(report.expenseLines())
                .extracting(line -> line.label() + "=" + line.amount())
                .containsExactly(
                        "Alimentari=970.00", "Rate e finanziamenti=800.00", "Investimenti / Versamenti PAC=200.00");
        assertThat(report.expenseLines().stream()
                        .mapToInt(it.musina.reports.ReportService.CategoryLine::weight)
                        .sum())
                .isEqualTo(1_000_000);
        assertThat(report.incomeLines().stream()
                        .mapToInt(it.musina.reports.ReportService.CategoryLine::weight)
                        .sum())
                .isEqualTo(1_000_000);
        assertThat(report.trend()).hasSize(12);
        var february = report.trend().getLast();
        assertThat(february.month()).isEqualTo("2025-02");
        assertThat(february.income()).isEqualTo("3500.00");
        assertThat(february.expenses()).isEqualTo("1970.00");
        assertThat(february.movements()).isEqualTo(8);
        assertThat(report.trend().getFirst().movements()).isZero();
        // Drill-down: stessa partizione dei totali, anche per i movimenti senza categoria.
        var outflows = reports.movements(
                f.family,
                "accounts",
                f.account,
                report.dateKind(),
                report.from(),
                report.to(),
                CategoryNature.OTHER_OUTFLOW,
                null,
                false,
                0,
                50);
        assertThat(outflows.total()).isEqualTo(2);
        assertThat(reports.movements(
                                f.family,
                                "accounts",
                                f.account,
                                report.dateKind(),
                                report.from(),
                                report.to(),
                                null,
                                null,
                                true,
                                0,
                                50)
                        .items())
                .extracting(it.musina.reports.ReportService.ReportMovement::amount)
                .containsExactly("-40.00");
        String path = "/api/reports/accounts/" + f.account;
        assertThat(anonymous.get(path).statusCode()).isEqualTo(401);
        assertThat(foreign.get(path).statusCode()).isEqualTo(404);
        assertThat(member.get(path + "/movements?categoryId=" + catalogCategory(other, 100))
                        .statusCode())
                .isEqualTo(404);
        assertThat(json.readTree(member.get(path).body()).get("difference").asText())
                .isEqualTo("1530.00");
        // La natura si cambia sulla categoria e sposta tutti i suoi movimenti nella nuova sezione.
        UUID food = catalogCategory(f, 100);
        String nature = "/api/merchant-categories/" + food + "/nature";
        assertThat(member.send("PUT", nature, Map.of("nature", "OTHER_OUTFLOW"), false)
                        .statusCode())
                .isEqualTo(403);
        assertThat(foreign.send("PUT", nature, Map.of("nature", "OTHER_OUTFLOW"), true)
                        .statusCode())
                .isEqualTo(404);
        assertThat(member.send("PUT", nature, Map.of("nature", "ALTRO"), true).statusCode())
                .isEqualTo(400);
        assertThat(member.send("PUT", nature, Map.of("nature", "OTHER_OUTFLOW"), true)
                        .statusCode())
                .isEqualTo(200);
        var moved = reports.report(f.family, "accounts", f.account, null, null, null);
        assertThat(moved.consumption()).isEqualTo("0.00");
        assertThat(moved.otherOutflow()).isEqualTo("1970.00");
        assertThat(moved.difference()).isEqualTo("1530.00");
        assertThat(moved.balanced()).isTrue();
    }

    @Test
    void groupSummaryKeepsTransfersBetweenIncludedAccountsOutOfIncomeAndExpenses() {
        Fixture f = fixture();
        UUID owner = accounts.account(f.family, f.account).ownerIds().getFirst();
        UUID shared = accounts.saveAccount(
                        f.family,
                        null,
                        new AccountInput("Conto comune sintetico", OwnershipType.PERSONAL, List.of(owner), false))
                .id();
        var group =
                accounts.saveGroup(f.family, null, new GroupInput("Vista sintetica", List.of(owner), List.of(), false));
        var outgoing = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                qif("GIROCONTO VERSO COMUNE SINTETICO", "-100,00", "PAG.POS SUPERMERCATO SINTETICO", "-30,00"));
        service.confirm(f.family, outgoing.id(), new ConfirmInput(1, true));
        var incoming = service.upload(
                f.family, shared, f.user, "mps-qif-bank-v1", qif("GIROCONTO DA PERSONALE SINTETICO", "100,00"));
        service.confirm(f.family, incoming.id(), new ConfirmInput(1, true));
        var summary = summaries.group(f.family, group.id(), null, null, null);
        // I due lati del giroconto stanno fuori da entrate/uscite e si compensano nel netto dei trasferimenti.
        assertThat(summary.incoming()).isEqualTo("0.00");
        assertThat(summary.outgoing()).isEqualTo("30.00");
        assertThat(summary.net()).isEqualTo("-30.00");
        assertThat(summary.transfers())
                .isEqualTo(new it.musina.summaries.SummaryService.Transfers("100.00", "100.00", "0.00", 2));
        assertThat(summary.merchantCategorySlices())
                .extracting(it.musina.summaries.SummaryService.MerchantSlice::label)
                .containsExactly("Alimentari");
        assertThat(summary.incomingCategorySlices()).isEmpty();
        // Il singolo conto mostra il proprio lato come trasferimento, sempre fuori dalle uscite.
        var personal = summaries.account(f.family, f.account, null, null, null);
        assertThat(personal.outgoing()).isEqualTo("30.00");
        assertThat(personal.transfers().net()).isEqualTo("-100.00");
        assertThat(personal.net()).isEqualTo("-130.00");
    }

    private record Fixture(UUID family, UUID user, UUID account, String username) {}

    @Test
    void monthlySummaryUsesLatestConfirmedMonthAndExactTotalsBeyondOnePage() {
        Fixture f = fixture();
        var amounts = new ArrayList<>(Collections.nCopies(251, "-0,10"));
        amounts.add("30,00");
        var january = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                SyntheticStatements.qif("03/01/2026", amounts.toArray(String[]::new)));
        service.confirm(f.family, january.id(), new ConfirmInput(1, true));
        var february = service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", SyntheticStatements.qif("02/02/2026", "-3,40", "2,10"));
        service.confirm(f.family, february.id(), new ConfirmInput(1, true));
        service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", SyntheticStatements.qif("02/03/2026", "-100,00"));
        var latest = summaries.account(f.family, f.account, null, null, null);
        assertThat(latest.from()).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(latest.to()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(latest.dateKind()).isEqualTo(DateKind.OPERATION);
        assertThat(latest.incoming()).isEqualTo("2.10");
        assertThat(latest.outgoing()).isEqualTo("3.40");
        assertThat(latest.net()).isEqualTo("-1.30");
        assertThat(latest.movementCount()).isEqualTo(2);
        assertThat(latest.outgoingSlices().getFirst().weight()).isEqualTo(1000000);
        var januarySummary = summaries.account(
                f.family, f.account, DateKind.OPERATION, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));
        assertThat(januarySummary.movementCount()).isEqualTo(252);
        assertThat(januarySummary.outgoing()).isEqualTo("25.10");
        assertThat(januarySummary.net()).isEqualTo("4.90");
        var missing = summaries.account(
                f.family, f.account, DateKind.BOOKING, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));
        assertThat(missing.missingDate()).isEqualTo(254);
        assertThat(missing.movementCount()).isZero();
        assertThat(missing.outgoingSlices()).isEmpty();
        service.delete(f.family, february.id());
        assertThat(summaries.account(f.family, f.account, null, null, null).from())
                .isEqualTo(LocalDate.of(2026, 1, 1));
    }

    @Test
    void groupSummaryResolvesCurrentDynamicAccountsWithoutDuplicatesAndPreservesArchivedHistory() {
        Fixture f = fixture();
        UUID owner = accounts.account(f.family, f.account).ownerIds().getFirst();
        var group = accounts.saveGroup(
                f.family, null, new GroupInput("Gruppo sintetico", List.of(owner), List.of(f.account), false));
        var first = service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/01/2026", "-10,00"));
        service.confirm(f.family, first.id(), new ConfirmInput(1, true));
        assertThat(summaries.group(f.family, group.id(), null, null, null).outgoing())
                .isEqualTo("10.00");
        var second = accounts.saveAccount(
                f.family, null, new AccountInput("Secondo conto", OwnershipType.PERSONAL, List.of(owner), false));
        var next = service.upload(
                f.family, second.id(), f.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/01/2026", "-20,00"));
        service.confirm(f.family, next.id(), new ConfirmInput(1, true));
        var otherOwner = accounts.savePerson(f.family, null, new PersonInput("Seconda persona", false));
        var joint = accounts.saveAccount(
                f.family,
                null,
                new AccountInput("Conto comune", OwnershipType.JOINT, List.of(owner, otherOwner.id()), false));
        var jointBatch = service.upload(
                f.family,
                joint.id(),
                f.user,
                "mps-account-xlsx-v1",
                SyntheticStatements.xlsx(true, LocalDate.of(2026, 1, 3), "-40.00"));
        service.confirm(f.family, jointBatch.id(), new ConfirmInput(1, true));
        var dynamic = summaries.group(f.family, group.id(), null, null, null);
        assertThat(dynamic.outgoing()).isEqualTo("30.00");
        assertThat(dynamic.accounts()).hasSize(2);
        accounts.saveGroup(
                f.family,
                group.id(),
                new GroupInput(group.name(), List.of(owner), List.of(f.account, joint.id()), true));
        accounts.saveAccount(
                f.family,
                second.id(),
                new AccountInput(second.name(), second.ownershipType(), second.ownerIds(), true));
        var mixed = summaries.group(f.family, group.id(), null, null, null);
        assertThat(mixed.dateKind()).isEqualTo(DateKind.BOOKING);
        assertThat(mixed.outgoing()).isEqualTo("40.00");
        assertThat(mixed.missingDate()).isEqualTo(2);
        var operation = summaries.group(
                f.family, group.id(), DateKind.OPERATION, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));
        assertThat(operation.outgoing()).isEqualTo("30.00");
        assertThat(operation.missingDate()).isEqualTo(1);
        assertThat(operation.accounts()).hasSize(3);
        assertThat(operation.accounts().stream()
                        .filter(a -> a.id().equals(second.id()))
                        .findFirst()
                        .orElseThrow()
                        .archived())
                .isTrue();
        accounts.saveGroup(f.family, group.id(), new GroupInput(group.name(), List.of(), List.of(), false));
        var empty = summaries.group(f.family, group.id(), null, null, null);
        assertThat(empty.outgoing()).isEqualTo("0.00");
        assertThat(empty.accounts()).isEmpty();
    }

    @Test
    void monthlySummaryHttpEndpointsEnforceFamilyScopeAndValidateFilters() throws Exception {
        Fixture own = fixture(), other = fixture();
        Browser member = loggedIn(own), anon = new Browser();
        var group = accounts.saveGroup(
                own.family, null, new GroupInput("Gruppo proprio", List.of(), List.of(own.account), false));
        var foreignGroup = accounts.saveGroup(
                other.family, null, new GroupInput("Gruppo esterno", List.of(), List.of(other.account), false));
        for (String path :
                List.of("/api/accounts/" + own.account + "/summary", "/api/groups/" + group.id() + "/summary")) {
            assertThat(anon.get(path).statusCode()).isEqualTo(401);
            var response = member.get(path);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
            assertThat(json.readTree(response.body()).get("incoming").asText()).isEqualTo("0.00");
            assertThat(member.get(path + "?from=2026-01-02&to=2026-01-01").statusCode())
                    .isEqualTo(400);
            assertThat(member.get(path + "?from=2026-01-01").statusCode()).isEqualTo(400);
            assertThat(member.get(path + "?dateKind=UNKNOWN").statusCode()).isEqualTo(400);
        }
        for (String path : List.of(
                "/api/accounts/" + other.account + "/summary",
                "/api/groups/" + foreignGroup.id() + "/summary",
                "/api/groups/" + UUID.randomUUID() + "/summary"))
            assertThat(member.get(path).statusCode()).isEqualTo(404);
    }

    @Test
    void accountActivityIncludesAllConfirmedRowsAndFiltersSignsBeforePagination() throws Exception {
        Fixture f = fixture();
        String[] amounts = new String[52];
        Arrays.fill(amounts, "-10.30");
        amounts[0] = "99999999999999999.99";
        amounts[1] = "0.00";
        var batch = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-account-xlsx-v1",
                SyntheticStatements.xlsx(true, LocalDate.of(2025, 2, 3), amounts));
        assertThat(movementQueries
                        .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                        .total())
                .isZero();
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        var first = movementQueries.activity(f.family, f.account, MovementDirection.ALL, 0, 50);
        var second = movementQueries.activity(f.family, f.account, MovementDirection.ALL, 1, 50);
        assertThat(first.total()).isEqualTo(52);
        assertThat(first.items()).hasSize(50);
        assertThat(second.items()).hasSize(2);
        var ids = new HashSet<UUID>();
        first.items().forEach(item -> ids.add(item.id()));
        second.items().forEach(item -> ids.add(item.id()));
        assertThat(ids).hasSize(52);
        assertThat(first.items()).allSatisfy(item -> {
            assertThat(item.cause()).isEqualTo("Causale sintetica");
            assertThat(item.description()).isEqualTo("Operazione sintetica");
            assertThat(item.date()).isEqualTo(LocalDate.of(2025, 2, 3));
            assertThat(item.dateKind()).isEqualTo(DateKind.BOOKING);
        });
        var incoming = movementQueries.activity(f.family, f.account, MovementDirection.INCOMING, 0, 50);
        assertThat(incoming.total()).isEqualTo(1);
        assertThat(incoming.items().getFirst().amount()).isEqualTo("99999999999999999.99");
        assertThat(movementQueries
                        .activity(f.family, f.account, MovementDirection.OUTGOING, 0, 50)
                        .total())
                .isEqualTo(50);
        var response = loggedIn(f).get("/api/accounts/" + f.account + "/activity");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json.readTree(response.body()).get("total").asInt()).isEqualTo(52);
        assertThat(response.body()).doesNotContain("\"source\"", "\"payload\"", "original_content");
    }

    @Test
    void accountActivityExposesDateTypeAndDoesNotInventMissingCauses() {
        Fixture qif = fixture(), card = fixture(), valueOnly = fixture();
        var qifBatch = service.upload(
                qif.family, qif.account, qif.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/02/2025", "-10,30"));
        service.confirm(qif.family, qifBatch.id(), new ConfirmInput(1, true));
        var cardBatch = service.upload(
                card.family,
                card.account,
                card.user,
                "mps-quickard-xlsx-v1",
                SyntheticStatements.xlsx(false, LocalDate.of(2025, 2, 4), "-1.00"));
        service.confirm(card.family, cardBatch.id(), new ConfirmInput(1, true));
        for (Fixture f : List.of(qif, card)) {
            var activity = movementQueries.activity(f.family, f.account, MovementDirection.ALL, 0, 50);
            assertThat(activity.total()).isEqualTo(1);
            assertThat(activity.items().getFirst().dateKind()).isEqualTo(DateKind.OPERATION);
            assertThat(activity.items().getFirst().cause()).isNull();
        }
        var batch = service.upload(
                valueOnly.family,
                valueOnly.account,
                valueOnly.user,
                "mps-account-xlsx-v1",
                SyntheticStatements.xlsx(true, LocalDate.of(2025, 2, 3), "-1.00"));
        service.confirm(valueOnly.family, batch.id(), new ConfirmInput(1, true));
        jdbc.sql("UPDATE movements SET booking_date=NULL WHERE account_id=:id")
                .param("id", valueOnly.account)
                .update();
        var value = movementQueries
                .activity(valueOnly.family, valueOnly.account, MovementDirection.ALL, 0, 50)
                .items()
                .getFirst();
        assertThat(value.dateKind()).isEqualTo(DateKind.VALUE);
        assertThat(value.date()).isEqualTo(LocalDate.of(2025, 2, 2));
    }

    @Test
    void accountActivityHttpRequiresSessionAndFamilyAndValidatesFilters() throws Exception {
        Fixture f = fixture(), foreign = fixture();
        Browser member = loggedIn(f), anonymous = new Browser();
        String path = "/api/accounts/" + f.account + "/activity";
        assertThat(anonymous.get(path).statusCode()).isEqualTo(401);
        assertThat(member.get("/api/accounts/" + foreign.account + "/activity").statusCode())
                .isEqualTo(404);
        assertThat(member.get("/api/accounts/" + UUID.randomUUID() + "/activity")
                        .statusCode())
                .isEqualTo(404);
        for (String params : List.of("direction=UNKNOWN", "page=-1", "page=100001", "size=0", "size=201"))
            assertThat(member.get(path + "?" + params).statusCode()).as(params).isEqualTo(400);
        assertThat(member.get(path + "?direction=INCOMING").statusCode()).isEqualTo(200);
    }

    @Test
    void summaryGroupsBankOperationTypesWithoutChangingCashTotalsOrGroupScope() throws Exception {
        Fixture f = fixture();
        byte[] initial = SyntheticStatements.xlsx(
                true, LocalDate.of(2026, 2, 1), "-10.00", "-20.00", "-30.00", "-40.00", "-1.00", "-2.00", "100.00");
        byte[] bytes;
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(initial));
                var output = new java.io.ByteArrayOutputStream()) {
            String[] causes = {
                "PAGAMENTO POS",
                "ADDEBITO DIRETTO SEPA",
                "PRELIEVO BANCOMAT",
                "BONIFICO SEPA",
                "COMMISSIONI",
                "Causale sintetica",
                "PAGAMENTO POS"
            };
            for (int i = 0; i < causes.length; i++)
                book.getSheetAt(0).getRow(19 + i).getCell(3).setCellValue(causes[i]);
            book.write(output);
            bytes = output.toByteArray();
        }
        var batch = service.upload(f.family, f.account, f.user, "mps-account-xlsx-v1", bytes);
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        var summary = summaries.account(
                f.family, f.account, DateKind.BOOKING, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28));
        assertThat(summary.incoming()).isEqualTo("100.00");
        assertThat(summary.outgoing()).isEqualTo("103.00");
        assertThat(summary.net()).isEqualTo("-3.00");
        assertThat(summary.outgoingSlices())
                .extracting(it.musina.summaries.SummaryService.Slice::label)
                .containsExactly(
                        "Pagamenti POS",
                        "Addebiti SEPA",
                        "Prelievi",
                        "Bonifici",
                        "Commissioni e spese bancarie",
                        "Da classificare");
        assertThat(summary.outgoingSlices())
                .extracting(it.musina.summaries.SummaryService.Slice::amount)
                .containsExactly("10.00", "20.00", "30.00", "40.00", "1.00", "2.00");
        assertThat(summary.outgoingSlices().stream()
                        .mapToInt(it.musina.summaries.SummaryService.Slice::weight)
                        .sum())
                .isEqualTo(1_000_000);
        var value = summaries.account(
                f.family, f.account, DateKind.VALUE, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));
        assertThat(value.outgoingSlices()).isEqualTo(summary.outgoingSlices());
        var empty = summaries.account(
                f.family, f.account, DateKind.BOOKING, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));
        assertThat(empty.outgoingSlices()).isEmpty();
        assertThat(movementQueries
                        .activity(
                                f.family,
                                f.account,
                                MovementDirection.ALL,
                                0,
                                50,
                                DateKind.BOOKING,
                                empty.from(),
                                empty.to())
                        .total())
                .isZero();
        var movements = movementQueries.activity(
                f.family, f.account, MovementDirection.ALL, 0, 50, DateKind.VALUE, value.from(), value.to());
        assertThat(movements.total()).isEqualTo(value.movementCount());
        assertThat(movements.items()).allSatisfy(item -> {
            assertThat(item.dateKind()).isEqualTo(DateKind.VALUE);
            assertThat(item.date()).isEqualTo(LocalDate.of(2026, 1, 31));
        });
        assertThat(movementQueries
                        .activity(
                                f.family,
                                f.account,
                                MovementDirection.OUTGOING,
                                0,
                                50,
                                DateKind.VALUE,
                                value.from(),
                                value.to())
                        .total())
                .isEqualTo(6);
        assertThat(movementQueries
                        .activity(
                                f.family,
                                f.account,
                                MovementDirection.ALL,
                                0,
                                50,
                                DateKind.OPERATION,
                                value.from(),
                                value.to())
                        .total())
                .isZero();
        var response = loggedIn(f)
                .get("/api/accounts/" + f.account + "/activity?dateKind=VALUE&from=2026-01-01&to=2026-01-31");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json.readTree(response.body()).get("total").asInt()).isEqualTo(7);
        var pos = movementQueries.activity(
                f.family,
                f.account,
                MovementDirection.OUTGOING,
                0,
                1,
                DateKind.BOOKING,
                summary.from(),
                summary.to(),
                BankOperationType.POS);
        assertThat(pos.total()).isEqualTo(1);
        assertThat(pos.items().getFirst().amount()).isEqualTo("-10.00");
        assertThat(pos.items().getFirst().operationType()).isEqualTo(BankOperationType.POS);
        assertThat(movementQueries
                        .activity(
                                f.family,
                                f.account,
                                MovementDirection.OUTGOING,
                                1,
                                1,
                                DateKind.BOOKING,
                                summary.from(),
                                summary.to(),
                                BankOperationType.POS)
                        .items())
                .isEmpty();
        var unknown = movementQueries.activity(
                f.family,
                f.account,
                MovementDirection.OUTGOING,
                0,
                50,
                DateKind.BOOKING,
                summary.from(),
                summary.to(),
                BankOperationType.UNKNOWN);
        assertThat(unknown.total()).isEqualTo(1);
        assertThat(unknown.items().getFirst().amount()).isEqualTo("-2.00");
        Browser browser = loggedIn(f);
        var filtered = browser.get("/api/accounts/" + f.account
                + "/activity?direction=OUTGOING&operationType=SEPA&dateKind=BOOKING&from=2026-02-01&to=2026-02-28");
        assertThat(filtered.statusCode()).isEqualTo(200);
        assertThat(json.readTree(filtered.body()).get("total").asInt()).isEqualTo(1);
        assertThat(json.readTree(filtered.body())
                        .get("items")
                        .get(0)
                        .get("amount")
                        .asText())
                .isEqualTo("-20.00");
        assertThat(browser.get("/api/accounts/" + f.account + "/activity?operationType=INVALID")
                        .statusCode())
                .isEqualTo(400);
        UUID owner = accounts.account(f.family, f.account).ownerIds().getFirst();
        var group = accounts.saveGroup(
                f.family, null, new GroupInput("Gruppo sintetico", List.of(owner), List.of(f.account), false));
        assertThat(summaries
                        .group(f.family, group.id(), DateKind.BOOKING, summary.from(), summary.to())
                        .outgoingSlices())
                .isEqualTo(summary.outgoingSlices());
    }

    @Test
    void manualOperationTypesPersistAndDriveSummaryWithoutChangingBankData() throws Exception {
        Fixture f = fixture();
        byte[] bytes =
                "!Type:Bank\nD03/02/2025\nPVoce sintetica non riconosciuta\nT-20,00\n^\nD03/02/2025\nPPAG.POS ESERCENTE SINTETICO\nT-10,00\n^\n"
                        .getBytes(StandardCharsets.UTF_8);
        var batch = service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes);
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        var initial = movementQueries.activity(f.family, f.account, MovementDirection.ALL, 0, 50);
        var unknown = initial.items().stream()
                .filter(item -> item.amount().equals("-20.00"))
                .findFirst()
                .orElseThrow();
        var pos = initial.items().stream()
                .filter(item -> item.amount().equals("-10.00"))
                .findFirst()
                .orElseThrow();
        assertThat(unknown.operationType()).isEqualTo(BankOperationType.UNKNOWN);
        Browser browser = loggedIn(f);
        String path = "/api/accounts/" + f.account + "/movements/" + unknown.id() + "/operation-type";
        assertThat(browser.send("PUT", path, Map.of("version", 0, "automatic", false, "operationType", "TAX"), true)
                        .statusCode())
                .isEqualTo(204);
        movementCategories.classify(
                f.family, f.account, pos.id(), f.user, new OperationTypeInput(0, BankOperationType.CARD, false));
        var after = movementQueries.activity(f.family, f.account, MovementDirection.ALL, 0, 50);
        var manual = after.items().stream()
                .filter(item -> item.id().equals(unknown.id()))
                .findFirst()
                .orElseThrow();
        assertThat(manual.operationType()).isEqualTo(BankOperationType.TAX);
        assertThat(manual.manualOperationType()).isEqualTo(BankOperationType.TAX);
        assertThat(manual.operationTypeSource()).isEqualTo(OperationTypeSource.MANUAL);
        assertThat(manual.operationTypeVersion()).isEqualTo(1);
        assertThat(manual.amount()).isEqualTo(unknown.amount());
        assertThat(manual.date()).isEqualTo(unknown.date());
        assertThat(manual.description()).isEqualTo(unknown.description());
        assertThat(after.items().stream()
                        .filter(item -> item.id().equals(pos.id()))
                        .findFirst()
                        .orElseThrow()
                        .operationType())
                .isEqualTo(BankOperationType.CARD);
        var summary = summaries.account(f.family, f.account, null, null, null);
        assertThat(summary.outgoing()).isEqualTo("30.00");
        assertThat(summary.net()).isEqualTo("-30.00");
        assertThat(summary.outgoingSlices())
                .extracting(it.musina.summaries.SummaryService.Slice::label)
                .containsExactlyInAnyOrder("Pagamenti con carta", "Imposte e tributi");
        assertThat(movementQueries
                        .activity(
                                f.family,
                                f.account,
                                MovementDirection.OUTGOING,
                                0,
                                50,
                                DateKind.OPERATION,
                                summary.from(),
                                summary.to(),
                                BankOperationType.TAX)
                        .total())
                .isEqualTo(1);
        assertThat(service.original(f.family, batch.id()).bytes()).isEqualTo(bytes);
        assertThat(service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes)
                        .id())
                .isEqualTo(batch.id());
        assertThat(jdbc.sql("SELECT operation_type_updated_by FROM movements WHERE id=:id")
                        .param("id", unknown.id())
                        .query(UUID.class)
                        .single())
                .isEqualTo(f.user);
        assertThat(loggedIn(f).get("/api/accounts/" + f.account + "/activity").body())
                .contains("MANUAL", "TAX");
        var account = accounts.account(f.family, f.account);
        accounts.saveAccount(
                f.family,
                f.account,
                new AccountInput(account.name(), account.ownershipType(), account.ownerIds(), true));
        var restore = new HashMap<String, Object>();
        restore.put("version", 1);
        restore.put("automatic", true);
        restore.put("operationType", null);
        assertThat(browser.send("PUT", path, restore, true).statusCode()).isEqualTo(204);
        var restored = movementQueries.activity(f.family, f.account, MovementDirection.ALL, 0, 50).items().stream()
                .filter(item -> item.id().equals(unknown.id()))
                .findFirst()
                .orElseThrow();
        assertThat(restored.operationType()).isEqualTo(BankOperationType.UNKNOWN);
        assertThat(restored.operationTypeSource()).isEqualTo(OperationTypeSource.AUTOMATIC);
        assertThat(restored.operationTypeVersion()).isEqualTo(2);
        service.delete(f.family, batch.id());
        assertThat(movementQueries
                        .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                        .items())
                .isEmpty();
    }

    @Test
    void manualOperationTypesRequireCsrfFamilyValidInputAndFreshVersion() throws Exception {
        Fixture own = fixture(), other = fixture();
        var batch = service.upload(
                own.family, own.account, own.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/02/2025", "-1,00"));
        service.confirm(own.family, batch.id(), new ConfirmInput(1, true));
        UUID movement = movementQueries
                .activity(own.family, own.account, MovementDirection.ALL, 0, 50)
                .items()
                .getFirst()
                .id();
        String path = "/api/accounts/" + own.account + "/movements/" + movement + "/operation-type";
        Map<String, Object> body = Map.of("version", 0, "automatic", false, "operationType", "POS");
        Browser anonymous = new Browser(), member = loggedIn(own), foreign = loggedIn(other);
        assertThat(anonymous.send("PUT", path, body, true).statusCode()).isEqualTo(401);
        assertThat(member.send("PUT", path, body, false).statusCode()).isEqualTo(403);
        assertThat(foreign.send("PUT", path, body, true).statusCode()).isEqualTo(404);
        assertThat(member.send(
                                "PUT",
                                "/api/accounts/" + other.account + "/movements/" + movement + "/operation-type",
                                body,
                                true)
                        .statusCode())
                .isEqualTo(404);
        assertThat(member.send(
                                "PUT",
                                "/api/accounts/" + own.account + "/movements/" + UUID.randomUUID() + "/operation-type",
                                body,
                                true)
                        .statusCode())
                .isEqualTo(404);
        for (var invalid : List.of(
                Map.of("automatic", false, "operationType", "POS"),
                Map.of("version", 0, "automatic", false),
                Map.of("version", 0, "automatic", true, "operationType", "POS"),
                Map.of("version", -1, "automatic", false, "operationType", "POS"),
                Map.of("version", 0, "automatic", false, "operationType", "INVALID")))
            assertThat(member.send("PUT", path, invalid, true).statusCode()).isEqualTo(400);
        assertThat(member.send("PUT", path, body, true).statusCode()).isEqualTo(204);
        assertThat(member.send("PUT", path, Map.of("version", 0, "automatic", false, "operationType", "TAX"), true)
                        .statusCode())
                .isEqualTo(409);
        assertThat(movementQueries
                        .activity(own.family, own.account, MovementDirection.ALL, 0, 50)
                        .items()
                        .getFirst()
                        .manualOperationType())
                .isEqualTo(BankOperationType.POS);
    }

    @Test
    void merchantCategoriesPersistFilterAndPreserveBankData() throws Exception {
        Fixture f = fixture();
        Browser browser = loggedIn(f);
        var catalog = json.readTree(browser.get("/api/merchant-categories").body());
        assertThat(catalog.size()).isEqualTo(26);
        assertThat(java.util.stream.StreamSupport.stream(catalog.spliterator(), false)
                        .map(item -> item.get("macrocategory").asText())
                        .distinct()
                        .toList())
                .containsExactly(
                        "Alimentari",
                        "Ristorazione",
                        "Casa",
                        "Trasporti",
                        "Salute",
                        "Cura personale",
                        "Abbigliamento",
                        "Sport",
                        "Tempo libero",
                        "Tecnologia",
                        "Animali domestici",
                        "Viaggi e vacanze",
                        "Regali e ricorrenze",
                        "Servizi",
                        "Altro",
                        "Addebiti SEPA",
                        "Prelievi",
                        "Commissioni e spese bancarie",
                        "Giroconti",
                        "Ricariche",
                        "Imposte e tributi",
                        "Rate e finanziamenti",
                        "Stipendi",
                        "Altre operazioni",
                        "Investimenti / Versamenti PAC",
                        "Altre entrate");
        var supermarket = java.util.stream.StreamSupport.stream(catalog.spliterator(), false)
                .filter(item -> item.get("name").asText().equals("Alimentari"))
                .findFirst()
                .orElseThrow();
        assertThat(supermarket.get("macrocategory").asText()).isEqualTo("Alimentari");
        assertThat(supermarket.get("subcategory").isNull()).isTrue();
        byte[] bytes =
                "!Type:Bank\nD03/02/2025\nPPAG.POS ESERCENTE SINTETICO\nT-20,00\n^\nD03/02/2025\nPPAG.POS ALTRO SINTETICO\nT-10,00\n^\n"
                        .getBytes(StandardCharsets.UTF_8);
        var batch = service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes);
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        var before = movementQueries
                .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                .items()
                .getFirst();
        var created = browser.send("POST", "/api/merchant-categories", Map.of("name", "Alimentari"), true);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        UUID category = UUID.fromString(json.readTree(created.body()).get("id").asText());
        assertThat(json.readTree(browser.send("POST", "/api/merchant-categories", Map.of("name", " alimentari "), true)
                                .body())
                        .get("id")
                        .asText())
                .isEqualTo(category.toString());
        String path = "/api/accounts/" + f.account + "/movements/" + before.id() + "/merchant-category";
        assertThat(browser.send("PUT", path, Map.of("version", 0, "categoryId", category), true)
                        .statusCode())
                .isEqualTo(204);
        var filtered = movementQueries.activity(
                f.family,
                f.account,
                MovementDirection.OUTGOING,
                0,
                1,
                DateKind.OPERATION,
                null,
                null,
                BankOperationType.POS,
                category,
                false);
        assertThat(filtered.total()).isEqualTo(1);
        var after = filtered.items().getFirst();
        assertThat(after.merchantCategoryName()).isEqualTo("Alimentari");
        assertThat(after.merchantCategoryVersion()).isEqualTo(1);
        assertThat(after.amount()).isEqualTo(before.amount());
        assertThat(after.description()).isEqualTo(before.description());
        assertThat(after.date()).isEqualTo(before.date());
        assertThat(movementQueries
                        .activity(
                                f.family,
                                f.account,
                                MovementDirection.OUTGOING,
                                0,
                                1,
                                DateKind.OPERATION,
                                null,
                                null,
                                BankOperationType.POS,
                                null,
                                true)
                        .total())
                .isEqualTo(1);
        var summary = summaries.account(f.family, f.account, null, null, null);
        assertThat(summary.outgoing()).isEqualTo("30.00");
        assertThat(summary.merchantCategorySlices())
                .extracting(it.musina.summaries.SummaryService.MerchantSlice::label)
                .containsExactly("Alimentari", "Da categorizzare");
        assertThat(summary.merchantCategorySlices().stream()
                        .mapToInt(it.musina.summaries.SummaryService.MerchantSlice::weight)
                        .sum())
                .isEqualTo(1_000_000);
        assertThat(service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes)
                        .id())
                .isEqualTo(batch.id());
        assertThat(service.original(f.family, batch.id()).bytes()).isEqualTo(bytes);
        assertThat(loggedIn(f)
                        .get("/api/accounts/" + f.account + "/activity?merchantCategoryId=" + category)
                        .body())
                .contains("Alimentari");
        movementCategories.classify(
                f.family, f.account, before.id(), f.user, new OperationTypeInput(0, BankOperationType.CARD, false));
        assertThat(summaries.account(f.family, f.account, null, null, null).merchantCategorySlices())
                .anyMatch(slice -> category.equals(slice.categoryId()));
        movementCategories.categorize(
                f.family, f.account, before.id(), f.user, new MerchantCategoryAssignment(1, null));
        assertThat(movementQueries
                        .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                        .items())
                .allMatch(item -> item.merchantCategoryId() == null);
        UUID subcategory = UUID.fromString(supermarket.get("id").asText());
        movementCategories.categorize(
                f.family, f.account, before.id(), f.user, new MerchantCategoryAssignment(2, subcategory));
        assertThat(summaries.account(f.family, f.account, null, null, null).merchantCategorySlices())
                .anyMatch(slice -> slice.label().equals("Alimentari") && subcategory.equals(slice.categoryId()));
    }

    @Test
    void merchantCategoriesRequireFamilyCsrfValidInputAndFreshVersion() throws Exception {
        Fixture own = fixture(), other = fixture();
        Browser member = loggedIn(own), foreign = loggedIn(other), anonymous = new Browser();
        String categories = "/api/merchant-categories";
        assertThat(anonymous.get(categories).statusCode()).isEqualTo(401);
        assertThat(anonymous
                        .send("POST", categories, Map.of("name", "Test"), true)
                        .statusCode())
                .isEqualTo(401);
        assertThat(member.send("POST", categories, Map.of("name", "Test"), false)
                        .statusCode())
                .isEqualTo(403);
        for (String invalid : List.of(" ", "x".repeat(81)))
            assertThat(member.send("POST", categories, Map.of("name", invalid), true)
                            .statusCode())
                    .isEqualTo(400);
        UUID category = UUID.fromString(json.readTree(member.send("POST", categories, Map.of("name", "Test"), true)
                        .body())
                .get("id")
                .asText());
        assertThat(foreign.get(categories).body()).doesNotContain(category.toString());
        var batch = service.upload(
                own.family, own.account, own.user, "mps-qif-bank-v1", SyntheticStatements.qif("03/02/2025", "-1,00"));
        service.confirm(own.family, batch.id(), new ConfirmInput(1, true));
        UUID movement = movementQueries
                .activity(own.family, own.account, MovementDirection.ALL, 0, 50)
                .items()
                .getFirst()
                .id();
        String path = "/api/accounts/" + own.account + "/movements/" + movement + "/merchant-category";
        var body = Map.of("version", 0, "categoryId", category);
        assertThat(anonymous.send("PUT", path, body, true).statusCode()).isEqualTo(401);
        assertThat(member.send("PUT", path, body, false).statusCode()).isEqualTo(403);
        assertThat(foreign.send("PUT", path, body, true).statusCode()).isEqualTo(404);
        assertThat(member.send("PUT", path, Map.of("version", -1, "categoryId", category), true)
                        .statusCode())
                .isEqualTo(400);
        assertThat(member.send("PUT", path, Map.of("categoryId", category), true)
                        .statusCode())
                .isEqualTo(400);
        movementCategories.classify(
                own.family, own.account, movement, own.user, new OperationTypeInput(0, BankOperationType.POS, false));
        UUID foreignCategory =
                UUID.fromString(json.readTree(foreign.send("POST", categories, Map.of("name", "Altro"), true)
                                .body())
                        .get("id")
                        .asText());
        assertThat(member.send("PUT", path, Map.of("version", 0, "categoryId", foreignCategory), true)
                        .statusCode())
                .isEqualTo(404);
        assertThat(member.get("/api/accounts/" + own.account + "/activity?merchantCategoryId=" + foreignCategory)
                        .statusCode())
                .isEqualTo(404);
        // Il cambio di tipo ricalcola la categoria automatica e ne incrementa la versione.
        int fresh = movementQueries
                .activity(own.family, own.account, MovementDirection.ALL, 0, 50)
                .items()
                .getFirst()
                .merchantCategoryVersion();
        var freshBody = Map.of("version", fresh, "categoryId", category);
        assertThat(member.send("PUT", path, freshBody, true).statusCode()).isEqualTo(204);
        assertThat(member.send("PUT", path, freshBody, true).statusCode()).isEqualTo(409);
    }

    @Test
    void merchantCategoriesDeleteUnusedAndDisableUsedWithoutSubcategories() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser member = loggedIn(f), foreign = loggedIn(other), anonymous = new Browser();
        String base = "/api/merchant-categories";
        UUID used = UUID.fromString(json.readTree(member.send("POST", base, Map.of("name", "Usata sintetica"), true)
                        .body())
                .get("id")
                .asText());
        UUID unused =
                UUID.fromString(json.readTree(member.send("POST", base, Map.of("name", "Inutilizzata sintetica"), true)
                                .body())
                        .get("id")
                        .asText());
        assertThat(member.send("POST", base, Map.of("name", "Sottocategoria", "parentId", used), true)
                        .statusCode())
                .isEqualTo(400);
        var batch = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                SyntheticStatements.qif("03/02/2025", "-1,00", "-2,00"));
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        var items = movementQueries
                .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                .items();
        movementCategories.categorize(
                f.family, f.account, items.getFirst().id(), f.user, new MerchantCategoryAssignment(0, used));
        assertThat(anonymous.send("DELETE", base + "/" + used, Map.of(), true).statusCode())
                .isEqualTo(401);
        assertThat(member.send("DELETE", base + "/" + used, Map.of(), false).statusCode())
                .isEqualTo(403);
        assertThat(foreign.send("DELETE", base + "/" + used, Map.of(), true).statusCode())
                .isEqualTo(404);
        assertThat(member.send("DELETE", base + "/" + unused, Map.of(), true).statusCode())
                .isEqualTo(204);
        assertThat(member.send("DELETE", base + "/" + used, Map.of(), true).statusCode())
                .isEqualTo(204);
        assertThat(member.get(base).body()).doesNotContain(used.toString(), unused.toString());
        assertThat(member.get(base + "?includeArchived=true").body())
                .contains(used.toString())
                .doesNotContain(unused.toString());
        assertThat(movementQueries
                        .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                        .items())
                .anyMatch(item -> used.equals(item.merchantCategoryId()));
        String assignment =
                "/api/accounts/" + f.account + "/movements/" + items.getLast().id() + "/merchant-category";
        assertThat(member.send("PUT", assignment, Map.of("version", 0, "categoryId", used), true)
                        .statusCode())
                .isEqualTo(409);
        movementCategories.categorize(
                f.family, f.account, items.getFirst().id(), f.user, new MerchantCategoryAssignment(1, null));
        assertThat(member.send("DELETE", base + "/" + used, Map.of(), true).statusCode())
                .isEqualTo(204);
        assertThat(member.get(base + "?includeArchived=true").body()).doesNotContain(used.toString());
    }

    @Test
    void merchantResolutionAtUploadLearnsAndPreservesManualChoices() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser browser = loggedIn(f), foreign = loggedIn(other), anonymous = new Browser();
        byte[] bytes =
                "!Type:Bank\nD03/02/2025\nPPAG.POS FARMACIA SINTETICA\nT-4,00\n^\nD03/02/2025\nPPAG.POS ESERCENTE ALFA\nT-10,00\n^\nD03/02/2025\nPPAG.POS ESERCENTE ALFA\nT-20,00\n^\nD03/02/2025\nPRIMBORSO SINTETICO\nT3,00\n^\n"
                        .getBytes(StandardCharsets.UTF_8);
        var batch = service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes);
        var initial = previews.rowCategories(f.family, batch.id());
        assertThat(initial.getFirst().categoryName()).isEqualTo("Salute");
        // Il rimborso non riconosciuto riceve la categoria di sistema; restano da scegliere i due POS.
        assertThat(initial.stream().filter(row -> row.categoryId() == null)).hasSize(2);
        assertThat(initial.getLast().categoryName()).isEqualTo("Altre operazioni");
        assertThat(movementQueries
                        .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                        .total())
                .isZero();
        String endpoint =
                "/api/imports/" + batch.id() + "/rows/" + initial.get(1).position() + "/category";
        UUID food = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=100")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        var body = Map.of("version", 0, "categoryId", food, "rememberMerchant", true);
        assertThat(anonymous.get("/api/imports/" + batch.id() + "/categories").statusCode())
                .isEqualTo(401);
        assertThat(foreign.get("/api/imports/" + batch.id() + "/categories").statusCode())
                .isEqualTo(404);
        assertThat(anonymous.send("PUT", endpoint, body, true).statusCode()).isEqualTo(401);
        assertThat(browser.send("PUT", endpoint, body, false).statusCode()).isEqualTo(403);
        assertThat(foreign.send("PUT", endpoint, body, true).statusCode()).isEqualTo(404);
        assertThat(browser.send(
                                "POST",
                                "/api/imports/" + batch.id() + "/confirm",
                                Map.of("version", 1, "accountConfirmed", true, "categoriesRequired", true),
                                true)
                        .statusCode())
                .isEqualTo(409);
        assertThat(browser.send("PUT", endpoint, body, true).statusCode()).isEqualTo(204);
        assertThat(browser.send("PUT", endpoint, body, true).statusCode()).isEqualTo(409);
        var after = previews.rowCategories(f.family, batch.id());
        assertThat(after.get(1).categoryId()).isEqualTo(food);
        assertThat(after.get(1).automatic()).isFalse();
        assertThat(after.get(2).categoryId()).isEqualTo(food);
        assertThat(after.get(2).automatic()).isTrue();
        UUID otherCategory = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=1500")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        previews.categorizeRow(
                f.family,
                batch.id(),
                after.get(3).position(),
                f.user,
                new MerchantCategoryAssignment(0, otherCategory, false));
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true, true));
        assertThat(service.original(f.family, batch.id()).bytes()).isEqualTo(bytes);
        assertThat(browser.send("PUT", endpoint, Map.of("version", 1, "categoryId", food), true)
                        .statusCode())
                .isEqualTo(409);
        var summary = summaries.account(f.family, f.account, null, null, null);
        assertThat(summary.incoming()).isEqualTo("3.00");
        assertThat(summary.outgoing()).isEqualTo("34.00");
        assertThat(summary.merchantCategorySlices())
                .anyMatch(slice ->
                        food.equals(slice.categoryId()) && slice.amount().equals("30.00"));
        var next = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                "!Type:Bank\nD03/03/2025\nPPAG.POS ESERCENTE ALFA\nT-7,00\n^\n".getBytes(StandardCharsets.UTF_8));
        var automatic = previews.rowCategories(f.family, next.id()).getFirst();
        assertThat(automatic.categoryId()).isEqualTo(food);
        assertThat(automatic.automatic()).isTrue();
        previews.categorizeRow(
                f.family,
                next.id(),
                automatic.position(),
                f.user,
                new MerchantCategoryAssignment(0, otherCategory, false));
        UUID temporary = UUID.fromString(
                json.readTree(browser.send("POST", "/api/merchant-categories", Map.of("name", "Solo anteprima"), true)
                                .body())
                        .get("id")
                        .asText());
        previews.categorizeRow(
                f.family, next.id(), automatic.position(), f.user, new MerchantCategoryAssignment(1, temporary, false));
        assertThat(browser.send("DELETE", "/api/merchant-categories/" + temporary, Map.of(), true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(previews.rowCategories(f.family, next.id()).getFirst().categoryId())
                .isNull();
        previews.categorizeRow(
                f.family,
                next.id(),
                automatic.position(),
                f.user,
                new MerchantCategoryAssignment(2, otherCategory, false));
        assertThat(service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes)
                        .id())
                .isEqualTo(batch.id());
        assertThat(previews.rowCategories(f.family, next.id()).getFirst().categoryId())
                .isEqualTo(otherCategory);
        assertThat(previews.rowCategories(
                                other.family,
                                service.upload(
                                                other.family,
                                                other.account,
                                                other.user,
                                                "mps-qif-bank-v1",
                                                "!Type:Bank\nD03/03/2025\nPPAG.POS ESERCENTE ALFA\nT-7,00\n^\n"
                                                        .getBytes(StandardCharsets.UTF_8))
                                        .id())
                        .getFirst()
                        .categoryId())
                .isNull();
    }

    @Test
    void merchantSimilarityResolvesPreviewVariantsAndRejectsAmbiguousCategories() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser browser = loggedIn(f), foreign = loggedIn(other), anonymous = new Browser();
        String[] merchants = {
            "PAG.POS EMPORIOSINTETICO ALFA",
            "PAG. POS EMPORIOSINTETCO ALFA RIF 123456789 04/02/2025",
            "PAG.POS EMPORIOSINTETICO ALFA MILANO",
            "PAG.POS EMPORIOSINTETICO BETA",
            "PAG.POS EMPORIOSINTETCO ALFA ROMA"
        };
        StringBuilder qif = new StringBuilder("!Type:Bank\n");
        for (String merchant : merchants)
            qif.append("D03/02/2025\nP").append(merchant).append("\nT-10,00\n^\n");
        byte[] bytes = qif.toString().getBytes(StandardCharsets.UTF_8);
        var batch = service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes);
        UUID food = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=100")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        UUID services = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=1400")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        var rows = previews.rowCategories(f.family, batch.id());
        previews.categorizeRow(
                f.family,
                batch.id(),
                rows.get(4).position(),
                f.user,
                new MerchantCategoryAssignment(0, services, false));
        previews.categorizeRow(
                f.family,
                batch.id(),
                rows.getFirst().position(),
                f.user,
                new MerchantCategoryAssignment(0, food, true));
        rows = previews.rowCategories(f.family, batch.id());
        assertThat(rows.get(1).categoryId()).isEqualTo(food);
        assertThat(rows.get(1).automatic()).isTrue();
        assertThat(rows.get(2).categoryId()).isEqualTo(food);
        assertThat(rows.get(3).categoryId()).isNull();
        assertThat(rows.get(4).categoryId()).isEqualTo(services);
        assertThat(rows.get(4).automatic()).isFalse();
        assertThat(merchantResolver.resolve(other.family, "EMPORIOSINTETCO ALFA"))
                .isNull();
        assertThat(merchantResolver.resolve(f.family, "EMPORIOSINTETICO ALFA FARMACIA"))
                .isNull();
        String endpoint = "/api/imports/" + batch.id() + "/categories/resolve";
        assertThat(anonymous.send("POST", endpoint, Map.of(), true).statusCode())
                .isEqualTo(401);
        assertThat(browser.send("POST", endpoint, Map.of(), false).statusCode()).isEqualTo(403);
        assertThat(foreign.send("POST", endpoint, Map.of(), true).statusCode()).isEqualTo(404);
        int stableVersion = rows.get(1).version();
        assertThat(browser.send("POST", endpoint, Map.of(), true).statusCode()).isEqualTo(200);
        assertThat(previews.rowCategories(f.family, batch.id()).get(1).version())
                .isEqualTo(stableVersion);
        // Due regole quasi equivalenti, di categorie diverse: chiedere la scelta.
        merchantResolver.remember(f.family, f.user, "EMPORIOSINTETCA ALFA", services);
        rows = previews.resolvePreview(f.family, batch.id(), f.user);
        assertThat(rows.get(1).categoryId()).isNull();
        assertThat(rows.getFirst().categoryId()).isEqualTo(food);
        assertThat(rows.getFirst().automatic()).isFalse();
        assertThat(rows.get(4).categoryId()).isEqualTo(services);
        assertThat(service.original(f.family, batch.id()).bytes()).isEqualTo(bytes);
        assertThat(movementQueries
                        .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                        .total())
                .isZero();
        var next = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                "!Type:Bank\nD03/03/2025\nPPAG.POS EMPORIOSINTETICO ALFA TORINO\nT-7,00\n^\n"
                        .getBytes(StandardCharsets.UTF_8));
        assertThat(previews.rowCategories(f.family, next.id()).getFirst().categoryId())
                .isEqualTo(food);
    }

    @Test
    void bankCausesSkipQuestionsWhilePosAndOrdinaryTransfersRequireCategories() throws Exception {
        Fixture f = fixture();
        Browser browser = loggedIn(f);
        byte[] bytes =
                "!Type:Bank\nD03/02/2025\nPGIROCONTO SINTETICO\nT-100,00\n^\nD03/02/2025\nPACCREDITO STIPENDIO SINTETICO\nT1500,00\n^\nD03/02/2025\nPBONIFICO BENEFICIARIO SINTETICO\nT-20,00\n^\nD03/02/2025\nPPAG.POS ESERCENTE SINTETICO\nT-10,00\n^\nD03/02/2025\nPADDEBITO SEPA CREDITORE SINTETICO\nT-30,00\n^\nD03/02/2025\nPVOCE SINTETICA\nT-5,00\n^\n"
                        .getBytes(StandardCharsets.UTF_8);
        var batch = service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes);
        var rows = previews.resolvePreview(f.family, batch.id(), f.user);
        assertThat(rows.stream().filter(row -> row.refinementRequired() && row.categoryId() == null))
                .hasSize(2);
        assertThat(rows.get(0).categoryName()).isEqualTo("Giroconti");
        assertThat(rows.get(1).categoryName()).isEqualTo("Stipendi");
        assertThat(rows.get(4).categoryName()).isEqualTo("Addebiti SEPA");
        assertThat(rows.get(5).categoryName()).isEqualTo("Altre operazioni");
        String confirm = "/api/imports/" + batch.id() + "/confirm";
        assertThat(browser.send(
                                "POST",
                                confirm,
                                Map.of("version", 1, "accountConfirmed", true, "categoriesRequired", true),
                                true)
                        .statusCode())
                .isEqualTo(409);
        UUID home = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=300")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        UUID food = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=100")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        previews.categorizeRow(
                f.family, batch.id(), rows.get(2).position(), f.user, new MerchantCategoryAssignment(0, home, false));
        previews.categorizeRow(
                f.family, batch.id(), rows.get(3).position(), f.user, new MerchantCategoryAssignment(0, food, false));
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true, true));
        var activity = movementQueries.activity(f.family, f.account, MovementDirection.ALL, 0, 50);
        assertThat(activity.items())
                .extracting(AccountActivityItem::merchantCategoryName)
                .containsExactlyInAnyOrder(
                        "Giroconti", "Stipendi", "Casa", "Alimentari", "Addebiti SEPA", "Altre operazioni");
        assertThat(movementQueries
                        .movements(f.family, f.account, DateKind.OPERATION, null, null, batch.id(), 0, 50)
                        .items())
                .extracting(MovementView::classification)
                .contains("Giroconti", "Stipendi", "Casa");
        var summary = summaries.account(f.family, f.account, null, null, null);
        assertThat(summary.incoming()).isEqualTo("1500.00");
        // Il giroconto (natura trasferimento) resta fuori dalle uscite e dai grafici, nel netto dei trasferimenti.
        assertThat(summary.outgoing()).isEqualTo("65.00");
        assertThat(summary.transfers().net()).isEqualTo("-100.00");
        assertThat(summary.merchantCategorySlices())
                .extracting(it.musina.summaries.SummaryService.MerchantSlice::label)
                .containsExactlyInAnyOrder("Casa", "Alimentari", "Addebiti SEPA", "Altre operazioni");
        // Entrate per categoria, separate dalle uscite e con pesi sul solo totale delle entrate.
        assertThat(summary.incomingCategorySlices()).hasSize(1);
        assertThat(summary.incomingCategorySlices().getFirst())
                .isEqualTo(new it.musina.summaries.SummaryService.MerchantSlice(
                        systemCategory(f, "SALARY"), "Stipendi", "1500.00", 1_000_000));
        UUID giroconti = jdbc.sql(
                        "SELECT id FROM merchant_categories WHERE family_id=:f AND system_key='INTERNAL_TRANSFER'")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        var filter = movementQueries.activity(
                f.family,
                f.account,
                MovementDirection.OUTGOING,
                0,
                1,
                DateKind.OPERATION,
                summary.from(),
                summary.to(),
                null,
                giroconti,
                false);
        assertThat(filter.total()).isEqualTo(1);
        assertThat(filter.items().getFirst().merchantCategoryName()).isEqualTo("Giroconti");
        assertThat(filter.items().getFirst().categoryAutomatic()).isTrue();
        assertThat(movementQueries
                        .activity(
                                f.family,
                                f.account,
                                MovementDirection.OUTGOING,
                                0,
                                50,
                                DateKind.OPERATION,
                                summary.from(),
                                summary.to(),
                                null,
                                null,
                                true)
                        .total())
                .isZero();
        assertThat(service.original(f.family, batch.id()).bytes()).isEqualTo(bytes);
        assertThat(browser.get("/api/accounts/" + f.account + "/activity?merchantCategoryId=" + giroconti)
                        .body())
                .contains("Giroconti");
    }

    @Test
    void explicitPreviewBulkHasAccurateCountAndSingleSaveDoesNotLearn() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser member = loggedIn(f), foreign = loggedIn(other), anonymous = new Browser();
        String[] names = {
            "PAG.POS ESERCENTE PANI BUONI DEL 01/02/2025 ORE 09:31 N CARTA 12345678",
            "PAG.POS ESERCENTE PANI BUONI DEL 02/02/2025 ORE 15:42 N CARTA 87654321",
            "PAG.POS ESERCENTE PANI CATTIVI DEL 03/02/2025",
            "PAG.POS ESERCENTE PANI BUONI DEL 04/02/2025"
        };
        StringBuilder text = new StringBuilder("!Type:Bank\n");
        for (String name : names) text.append("D03/02/2025\nP").append(name).append("\nT-1,00\n^\n");
        var batch = service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", text.toString().getBytes(StandardCharsets.UTF_8));
        var rows = previews.rowCategories(f.family, batch.id());
        UUID food = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=100")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        UUID home = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=300")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        previews.categorizeRow(
                f.family, batch.id(), rows.get(3).position(), f.user, new MerchantCategoryAssignment(0, home));
        String path = "/api/imports/" + batch.id() + "/rows/" + rows.getFirst().position();
        assertThat(json.readTree(member.get(path + "/similar").body())
                        .get("count")
                        .asInt())
                .isEqualTo(2);
        assertThat(anonymous.get(path + "/similar").statusCode()).isEqualTo(401);
        assertThat(foreign.get(path + "/similar").statusCode()).isEqualTo(404);
        assertThat(member.send("PUT", path + "/category", Map.of("version", 0, "categoryId", food), true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(previews.rowCategories(f.family, batch.id()).get(1).categoryId())
                .isNull();
        assertThat(jdbc.sql("SELECT count(*) FROM merchant_category_rules WHERE family_id=:f")
                        .param("f", f.family)
                        .query(Long.class)
                        .single())
                .isZero();
        var body = Map.of("version", 1, "categoryId", food, "expectedCount", 2);
        assertThat(anonymous
                        .send("POST", path + "/category/similar", body, true)
                        .statusCode())
                .isEqualTo(401);
        assertThat(foreign.send("POST", path + "/category/similar", body, true).statusCode())
                .isEqualTo(404);
        assertThat(member.send("POST", path + "/category/similar", body, false).statusCode())
                .isEqualTo(403);
        assertThat(member.send(
                                "POST",
                                path + "/category/similar",
                                Map.of("version", 1, "categoryId", food, "expectedCount", 3),
                                true)
                        .statusCode())
                .isEqualTo(409);
        assertThat(member.send("POST", path + "/category/similar", Map.of("version", 1, "categoryId", food), true)
                        .statusCode())
                .isEqualTo(400);
        assertThat(member.send("POST", path + "/category/similar", body, true).statusCode())
                .isEqualTo(200);
        rows = previews.rowCategories(f.family, batch.id());
        assertThat(rows.getFirst().categoryId()).isEqualTo(food);
        assertThat(rows.get(1).categoryId()).isEqualTo(food);
        assertThat(rows.get(2).categoryId()).isNull();
        assertThat(rows.get(3).categoryId()).isEqualTo(home);
        assertThat(member.send("POST", path + "/category/similar", body, true).statusCode())
                .isEqualTo(409);
        // Regole vecchie con metadati variabili vengono interpretate senza riscriverle.
        UUID otherFood = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=100")
                .param("f", other.family)
                .query(UUID.class)
                .single();
        jdbc.sql(
                        "INSERT INTO merchant_category_rules(family_id,merchant_key,category_id,updated_by) VALUES (:f,:key,:c,:u)")
                .param("f", other.family)
                .param(
                        "key",
                        "OPERAZIONE DATA 01 02 25 ORA 09 31 ESERCENTE PANI BUONI DEL 01 02 25 ORE 09 31 N CARTA 12345678")
                .param("c", otherFood)
                .param("u", other.user)
                .update();
        assertThat(merchantResolver.resolve(other.family, names[1])).isEqualTo(otherFood);
        assertThat(merchantResolver.resolve(f.family, names[1])).isEqualTo(food);
    }

    @Test
    void explicitAccountBulkPreservesOtherManualChoicesAndBankData() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser member = loggedIn(f), foreign = loggedIn(other), anonymous = new Browser();
        String[] names = {
            "PAG.POS ESERCENTE PANI BUONI DEL 01/02/2025 N CARTA 12345678",
            "PAG.POS ESERCENTE PANI BUONI DEL 02/02/2025 N CARTA 87654321",
            "PAG.POS ESERCENTE PANI CATTIVI DEL 03/02/2025",
            "PAG.POS ESERCENTE PANI BUONI DEL 04/02/2025"
        };
        StringBuilder text = new StringBuilder("!Type:Bank\n");
        for (String name : names) text.append("D03/02/2025\nP").append(name).append("\nT-1,00\n^\n");
        byte[] original = text.toString().getBytes(StandardCharsets.UTF_8);
        var batch = service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", original);
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        var items = movementQueries
                .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                .items();
        var current = items.stream()
                .filter(item -> item.description().equals(names[0]))
                .findFirst()
                .orElseThrow();
        var existing = items.stream()
                .filter(item -> item.description().equals(names[3]))
                .findFirst()
                .orElseThrow();
        UUID food = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=100")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        UUID home = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=300")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        movementCategories.categorize(
                f.family, f.account, existing.id(), f.user, new MerchantCategoryAssignment(0, home));
        String path = "/api/accounts/" + f.account + "/movements/" + current.id();
        assertThat(json.readTree(member.get(path + "/similar").body())
                        .get("count")
                        .asInt())
                .isEqualTo(2);
        assertThat(anonymous.get(path + "/similar").statusCode()).isEqualTo(401);
        assertThat(foreign.get(path + "/similar").statusCode()).isEqualTo(404);
        movementCategories.categorize(
                f.family, f.account, current.id(), f.user, new MerchantCategoryAssignment(0, food));
        var body = Map.of("version", 1, "categoryId", food, "expectedCount", 2);
        assertThat(anonymous
                        .send("POST", path + "/merchant-category/similar", body, true)
                        .statusCode())
                .isEqualTo(401);
        assertThat(foreign.send("POST", path + "/merchant-category/similar", body, true)
                        .statusCode())
                .isEqualTo(404);
        assertThat(member.send("POST", path + "/merchant-category/similar", body, false)
                        .statusCode())
                .isEqualTo(403);
        assertThat(member.send(
                                "POST",
                                path + "/merchant-category/similar",
                                Map.of("version", 1, "categoryId", food, "expectedCount", 3),
                                true)
                        .statusCode())
                .isEqualTo(409);
        assertThat(member.send(
                                "POST",
                                path + "/merchant-category/similar",
                                Map.of("version", 1, "categoryId", food),
                                true)
                        .statusCode())
                .isEqualTo(400);
        assertThat(member.send("POST", path + "/merchant-category/similar", body, true)
                        .statusCode())
                .isEqualTo(200);
        items = movementQueries
                .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                .items();
        assertThat(items.stream().filter(item -> food.equals(item.merchantCategoryId())))
                .hasSize(2);
        assertThat(items.stream().filter(item -> home.equals(item.merchantCategoryId())))
                .hasSize(1);
        assertThat(items.stream().filter(item -> item.merchantCategoryId() == null))
                .hasSize(1);
        assertThat(items).allMatch(item -> item.amount().equals("-1.00"));
        assertThat(service.original(f.family, batch.id()).bytes()).isEqualTo(original);
    }

    @Test
    void keywordPreviewCountsPersistsRulesAndPreservesExplicitChoices() throws Exception {
        Fixture f = fixture(), other = fixture();
        Browser member = loggedIn(f), foreign = loggedIn(other);
        String[] names = {
            "PAG.POS CANALE NEGOZIO ALFA IMP IN DIV ORIG 10 00 COM E 0 00",
            "PAG.POS CANALE ALFA NEGOZIO IMP IN DIV ORIG 40 50 COM E 1 20",
            "PAG.POS CANALE NEGOZIO ALFABETICO IMP IN DIV ORIG 10 00",
            "PAG.POS CANALE NEGOZIO ALFA ALTRA VOCE"
        };
        StringBuilder qif = new StringBuilder("!Type:Bank\n");
        for (String name : names) qif.append("D03/02/2025\nP").append(name).append("\nT-1,00\n^\n");
        byte[] bytes = qif.toString().getBytes(StandardCharsets.UTF_8);
        var batch = service.upload(f.family, f.account, f.user, "mps-qif-bank-v1", bytes);
        var rows = previews.rowCategories(f.family, batch.id());
        UUID food = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=100")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        UUID home = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=300")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        previews.categorizeRow(
                f.family, batch.id(), rows.get(3).position(), f.user, new MerchantCategoryAssignment(0, home));
        String path = "/api/imports/" + batch.id() + "/rows/" + rows.getFirst().position();
        assertThat(json.readTree(member.get(path + "/similar?keywords=negozio%20alfa")
                                .body())
                        .get("count")
                        .asInt())
                .isEqualTo(2);
        assertThat(json.readTree(member.get(path + "/similar?keywords=negozio%20assente")
                                .body())
                        .get("count")
                        .asInt())
                .isZero();
        assertThat(foreign.get(path + "/similar?keywords=negozio%20alfa").statusCode())
                .isEqualTo(404);
        assertThat(member.get(path + "/similar?keywords=%25").statusCode()).isEqualTo(400);
        previews.categorizeRow(
                f.family, batch.id(), rows.getFirst().position(), f.user, new MerchantCategoryAssignment(0, food));
        assertThat(jdbc.sql("SELECT count(*) FROM merchant_keyword_rules WHERE family_id=:f")
                        .param("f", f.family)
                        .query(Long.class)
                        .single())
                .isZero();
        var body = Map.of("version", 1, "categoryId", food, "expectedCount", 2, "keywords", "Alfa negozio");
        assertThat(member.send("POST", path + "/category/similar", body, false).statusCode())
                .isEqualTo(403);
        assertThat(foreign.send("POST", path + "/category/similar", body, true).statusCode())
                .isEqualTo(404);
        assertThat(member.send(
                                "POST",
                                path + "/category/similar",
                                Map.of(
                                        "version",
                                        1,
                                        "categoryId",
                                        food,
                                        "expectedCount",
                                        3,
                                        "keywords",
                                        "negozio alfa"),
                                true)
                        .statusCode())
                .isEqualTo(409);
        assertThat(member.send("POST", path + "/category/similar", body, true).statusCode())
                .isEqualTo(200);
        rows = previews.rowCategories(f.family, batch.id());
        assertThat(rows.get(1).categoryId()).isEqualTo(food);
        assertThat(rows.get(2).categoryId()).isNull();
        assertThat(rows.get(3).categoryId()).isEqualTo(home);
        assertThat(service.original(f.family, batch.id()).bytes()).isEqualTo(bytes);
        assertThat(jdbc.sql("SELECT keywords FROM merchant_keyword_rules WHERE family_id=:f")
                        .param("f", f.family)
                        .query(String.class)
                        .single())
                .isEqualTo("ALFA NEGOZIO");
        String nextDescription = "PAG.POS CANALE NEGOZIO ALFA IMPORTO 77 80";
        merchantResolver.remember(f.family, f.user, nextDescription, home);
        var next = service.upload(
                f.family,
                f.account,
                f.user,
                "mps-qif-bank-v1",
                ("!Type:Bank\nD03/03/2025\nP" + nextDescription
                                + "\nT-7,00\n^\nD03/03/2025\nPGIROCONTO NEGOZIO ALFA\nT-2,00\n^\n")
                        .getBytes(StandardCharsets.UTF_8));
        assertThat(previews.rowCategories(f.family, next.id()).getFirst().categoryId())
                .isEqualTo(food);
        // Le parole chiave valgono per ogni tipo bancario e prevalgono sulla categoria di sistema.
        assertThat(previews.rowCategories(f.family, next.id()).get(1).categoryName())
                .isEqualTo("Alimentari");
        assertThat(previews.rowCategories(f.family, next.id()).get(1).categoryId())
                .isEqualTo(food);
        assertThat(merchantResolver.resolve(other.family, nextDescription)).isNull();
        merchantResolver.rememberKeywords(f.family, f.user, "negozio", home);
        assertThat(merchantResolver.resolve(f.family, nextDescription)).isEqualTo(food);
        merchantResolver.rememberKeywords(f.family, f.user, "canale alfa", home);
        assertThat(merchantResolver.resolve(f.family, nextDescription)).isNull();
        merchantResolver.rememberKeywords(f.family, f.user, "canale negozio alfa", food);
        assertThat(merchantResolver.resolve(f.family, nextDescription)).isEqualTo(food);
    }

    @Test
    void keywordAccountBulkUsesSameWordsForCountAndAssignment() throws Exception {
        Fixture f = fixture();
        Browser member = loggedIn(f), anonymous = new Browser();
        String[] names = {
            "PAG.POS CANALE NEGOZIO ALFA IMP IN DIV ORIG 10 00",
            "PAG.POS CANALE ALFA NEGOZIO IMP IN DIV ORIG 40 50",
            "PAG.POS CANALE NEGOZIO ALFABETICO"
        };
        StringBuilder qif = new StringBuilder("!Type:Bank\n");
        for (String name : names) qif.append("D03/02/2025\nP").append(name).append("\nT-1,00\n^\n");
        var batch = service.upload(
                f.family, f.account, f.user, "mps-qif-bank-v1", qif.toString().getBytes(StandardCharsets.UTF_8));
        service.confirm(f.family, batch.id(), new ConfirmInput(1, true));
        var current = movementQueries.activity(f.family, f.account, MovementDirection.ALL, 0, 50).items().stream()
                .filter(item -> item.description().equals(names[0]))
                .findFirst()
                .orElseThrow();
        UUID food = jdbc.sql("SELECT id FROM merchant_categories WHERE family_id=:f AND catalog_order=100")
                .param("f", f.family)
                .query(UUID.class)
                .single();
        String path = "/api/accounts/" + f.account + "/movements/" + current.id();
        assertThat(json.readTree(member.get(path + "/similar?keywords=alfa%20negozio")
                                .body())
                        .get("count")
                        .asInt())
                .isEqualTo(2);
        assertThat(anonymous.get(path + "/similar?keywords=alfa%20negozio").statusCode())
                .isEqualTo(401);
        var body = Map.of("version", 0, "categoryId", food, "expectedCount", 2, "keywords", "alfa negozio");
        assertThat(anonymous
                        .send("POST", path + "/merchant-category/similar", body, true)
                        .statusCode())
                .isEqualTo(401);
        assertThat(member.send("POST", path + "/merchant-category/similar", body, true)
                        .statusCode())
                .isEqualTo(200);
        var items = movementQueries
                .activity(f.family, f.account, MovementDirection.ALL, 0, 50)
                .items();
        assertThat(items.stream().filter(item -> food.equals(item.merchantCategoryId())))
                .hasSize(2);
        assertThat(items.stream().filter(item -> item.merchantCategoryId() == null))
                .hasSize(1);
    }

    private Fixture fixture() {
        UUID family = UUID.randomUUID(), user = UUID.randomUUID();
        String name = "imports." + user;
        identity.createFamily(family, "Famiglia sintetica");
        identity.createUser(user, name, passwords.encode("synthetic-import-password"), family, "MEMBER");
        var person = accounts.savePerson(family, null, new PersonInput("Persona sintetica", false));
        var account = accounts.saveAccount(
                family, null, new AccountInput("Conto sintetico", OwnershipType.PERSONAL, List.of(person.id()), false));
        return new Fixture(family, user, account.id(), name);
    }

    private Browser loggedIn(Fixture f) throws Exception {
        Browser browser = new Browser();
        var token = json.readTree(browser.get("/api/auth/csrf").body());
        var request = browser.request("/api/auth/login")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header(token.get("headerName").asText(), token.get("token").asText())
                .POST(HttpRequest.BodyPublishers.ofString(
                        "username=" + f.username + "&password=synthetic-import-password"))
                .build();
        assertThat(browser.client
                        .send(request, HttpResponse.BodyHandlers.ofString())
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
                    .timeout(java.time.Duration.ofSeconds(20));
        }

        HttpResponse<String> get(String path) throws Exception {
            return client.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpRequest.Builder csrf(HttpRequest.Builder request, boolean enabled) throws Exception {
            if (enabled) {
                var token = json.readTree(get("/api/auth/csrf").body());
                request.header(
                        token.get("headerName").asText(), token.get("token").asText());
            }
            return request;
        }

        HttpResponse<String> send(String method, String path, Object body, boolean token) throws Exception {
            return client.send(
                    csrf(request(path).header("Content-Type", "application/json"), token)
                            .method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> upload(UUID account, String importer, byte[] bytes, boolean token) throws Exception {
            String boundary = "synthetic-" + UUID.randomUUID();
            var content = new ByteArrayOutputStream();
            content.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"importerId\"\r\n\r\n"
                            + importer + "\r\n--" + boundary
                            + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"synthetic.qif\"\r\nContent-Type: application/octet-stream\r\n\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            content.write(bytes);
            content.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return client.send(
                    csrf(
                                    request("/api/accounts/" + account + "/imports")
                                            .header("Content-Type", "multipart/form-data; boundary=" + boundary),
                                    token)
                            .POST(HttpRequest.BodyPublishers.ofByteArray(content.toByteArray()))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }
}
