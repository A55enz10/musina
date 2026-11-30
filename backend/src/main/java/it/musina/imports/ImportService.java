package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.security.MessageDigest;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Caricamento, conferma atomica, originali e cancellazione delle importazioni. */
@Service
@Transactional(readOnly = true)
public class ImportService {
    private final JdbcClient jdbc;
    private final ImporterRegistry registry;
    private final ObjectMapper json;
    private final MerchantResolver merchants;
    private final ClassificationService classification;
    private final FamilyGuard guard;
    private final ImportBatchReader batches;
    private final PreviewCategorizationService previews;

    public ImportService(
            JdbcClient jdbc,
            ImporterRegistry registry,
            ObjectMapper json,
            MerchantResolver merchants,
            ClassificationService classification,
            FamilyGuard guard,
            ImportBatchReader batches,
            PreviewCategorizationService previews) {
        this.jdbc = jdbc;
        this.registry = registry;
        this.json = json;
        this.merchants = merchants;
        this.classification = classification;
        this.guard = guard;
        this.batches = batches;
        this.previews = previews;
    }

    public List<BatchView> list(UUID family, UUID account) {
        return batches.list(family, account);
    }

    public BatchView batch(UUID family, UUID id) {
        return batches.batch(family, id);
    }

    @Transactional
    public BatchView upload(UUID family, UUID account, UUID actor, String importerId, byte[] bytes) {
        guard.lockFamily(family);
        guard.account(family, account, true);
        BankFileImporter importer = registry.require(importerId);
        if (bytes.length == 0 || bytes.length > MpsXlsxSupport.MAX_FILE)
            throw new ImportFailure("File vuoto o oltre il limite di 5 MiB");
        String digest;
        try {
            digest = HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 non disponibile");
        }
        var existing = jdbc.sql(
                        "SELECT id FROM import_batches WHERE family_id=:f AND account_id=:a AND file_sha256=:hash")
                .param("f", family)
                .param("a", account)
                .param("hash", digest)
                .query(UUID.class)
                .optional();
        if (existing.isPresent()) return batches.batch(family, existing.get());
        var rows = importer.analyze(bytes);
        int valid =
                (int) rows.stream().filter(r -> r.status() == RowStatus.VALID).count();
        int info = (int) rows.stream().filter(r -> r.status() == RowStatus.INFO).count();
        var dates = rows.stream()
                .filter(r -> r.status() == RowStatus.VALID)
                .flatMap(r -> r.dates().stream())
                .sorted()
                .toList();
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO import_batches(id,family_id,account_id,created_by,importer_id,parser_version,file_sha256,
                    original_content,status,valid_rows,info_rows,error_rows,first_date,last_date)
                VALUES (:id,:f,:a,:actor,:importer,:parser,:hash,:bytes,'PREVIEW',:valid,:info,:errors,:first,:last)
                """)
                .param("id", id)
                .param("f", family)
                .param("a", account)
                .param("actor", actor)
                .param("importer", importerId)
                .param("parser", importer.descriptor().version())
                .param("hash", digest)
                .param("bytes", bytes)
                .param("valid", valid)
                .param("info", info)
                .param("errors", rows.size() - valid - info)
                .param("first", dates.isEmpty() ? null : dates.getFirst(), java.sql.Types.DATE)
                .param("last", dates.isEmpty() ? null : dates.getLast(), java.sql.Types.DATE)
                .update();
        var resolution = merchants.forFamily(family);
        for (var row : rows) {
            var decision =
                    BankCategoryPolicy.decide(importer.cause(row), row.description(), null, importer.cardStatement());
            String merchant = row.status() == RowStatus.VALID && decision.refinementRequired()
                    ? MerchantResolver.key(row.description())
                    : null;
            UUID category = row.status() == RowStatus.VALID ? resolution.categorize(decision, row.description()) : null;
            jdbc.sql("""
                INSERT INTO import_rows(id,family_id,account_id,batch_id,source_position,payload,merchant_key,category_id)
                VALUES (:id,:f,:a,:batch,:pos,CAST(:payload AS jsonb),:merchant,:category)
                """)
                    .param("id", UUID.randomUUID())
                    .param("f", family)
                    .param("a", account)
                    .param("batch", id)
                    .param("pos", row.position())
                    .param("payload", json.writeValueAsString(row))
                    .param("merchant", merchant, java.sql.Types.VARCHAR)
                    .param("category", category, java.sql.Types.OTHER)
                    .update();
        }
        return batches.batch(family, id);
    }

    public Original original(UUID family, UUID id) {
        return jdbc.sql("SELECT original_content,importer_id FROM import_batches WHERE family_id=:f AND id=:id")
                .param("f", family)
                .param("id", id)
                .query((rs, row) -> new Original(
                        rs.getBytes("original_content"),
                        registry.require(rs.getString("importer_id"))
                                .descriptor()
                                .extension()))
                .optional()
                .orElseThrow(FamilyGuard::missing);
    }

    @Transactional
    public BatchView confirm(UUID family, UUID id, ConfirmInput input) {
        guard.lockFamily(family);
        var initial = batches.batch(family, id);
        guard.account(family, initial.accountId(), true);
        var current = batches.batch(family, id); // Rilettura dopo il lock: retry e conferme concorrenti convergono.
        if (current.status().equals("CONFIRMED")) return current;
        if (!Boolean.TRUE.equals(input.accountConfirmed()))
            throw new ImportFailure("Confermare che il file appartiene al conto selezionato");
        if (input.version() != current.version())
            throw FamilyGuard.conflict("Anteprima non aggiornata: ricaricare l'importazione.");
        if (current.errorRows() > 0 || current.validRows() == 0)
            throw FamilyGuard.conflict(
                    "L'intera importazione è bloccata: correggere gli errori nel file e caricarlo di nuovo.");
        // Le voci automatiche dell'anteprima seguono le regole correnti; le scelte manuali restano.
        classification.reclassifyPreview(family, id, null);
        if (input.categoriesRequired()
                && previews.rowCategories(family, id).stream()
                        .anyMatch(row -> row.refinementRequired() && row.categoryId() == null))
            throw FamilyGuard.conflict("Completa la categorizzazione di ogni riga prima di confermare.");
        boolean blocked = jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM import_batches old JOIN import_batches candidate ON candidate.id=:id AND candidate.family_id=old.family_id
                  WHERE old.family_id=:f AND old.account_id=candidate.account_id AND old.status='CONFIRMED'
                    AND (old.importer_id <> candidate.importer_id OR
                         (old.first_date <= candidate.last_date AND old.last_date >= candidate.first_date)))
                """)
                .param("id", id)
                .param("f", family)
                .query(Boolean.class)
                .single();
        if (blocked)
            throw FamilyGuard.conflict(
                    "Sovrapposizione o tracciato diverso da importazioni già confermate: serve un confronto esplicito. Nessun movimento aggiunto.");
        var stored = jdbc.sql(
                        "SELECT id,payload::text FROM import_rows WHERE family_id=:f AND batch_id=:id ORDER BY source_position")
                .param("f", family)
                .param("id", id)
                .query((rs, index) -> Map.entry(
                        rs.getObject("id", UUID.class), json.readValue(rs.getString("payload"), ParsedRow.class)))
                .list();
        var importer = registry.require(current.importerId());
        for (var entry : stored) {
            ParsedRow row = entry.getValue();
            if (row.status() != RowStatus.VALID) continue;
            UUID movement = UUID.randomUUID();
            String cause = importer.cause(row);
            var decision = BankCategoryPolicy.decide(cause, row.description(), null, importer.cardStatement());
            jdbc.sql("""
                    INSERT INTO movements(id,family_id,account_id,booking_date,value_date,operation_date,description,amount,
                        merchant_category_id,merchant_category_updated_at,merchant_category_updated_by,category_automatic,
                        source_cause,source_merchant_category,card_statement,auto_operation_type,refinement_required,
                        classification_version)
                    SELECT :id,:f,:a,:booking,:value,:operation,:description,:amount,
                        c.id,CASE WHEN c.id IS NOT NULL THEN CURRENT_TIMESTAMP END,
                        CASE WHEN c.id IS NOT NULL THEN coalesce(r.category_updated_by,b.created_by) END,c.id IS NOT NULL AND NOT r.category_manual,
                        :cause,:sourceMerchant,:card,:autoType,:refinement,:policy
                    FROM import_rows r JOIN import_batches b ON b.family_id=r.family_id AND b.id=r.batch_id
                    LEFT JOIN merchant_categories c ON c.family_id=r.family_id AND c.id=r.category_id AND NOT c.archived
                    WHERE r.family_id=:f AND r.id=:row
                    """)
                    .param("id", movement)
                    .param("f", family)
                    .param("a", current.accountId())
                    .param("row", entry.getKey())
                    .param("booking", row.bookingDate(), java.sql.Types.DATE)
                    .param("value", row.valueDate(), java.sql.Types.DATE)
                    .param("operation", row.operationDate(), java.sql.Types.DATE)
                    .param("description", row.description())
                    .param("amount", exactAmount(row.amount()))
                    .param("cause", cause, java.sql.Types.VARCHAR)
                    .param("sourceMerchant", importer.merchantCategory(row), java.sql.Types.VARCHAR)
                    .param("card", importer.cardStatement())
                    .param("autoType", decision.automaticType().name())
                    .param("refinement", decision.refinementRequired())
                    .param("policy", BankCategoryPolicy.VERSION)
                    .update();
            jdbc.sql(
                            "INSERT INTO movement_sources(family_id,account_id,source_row_id,movement_id) VALUES (:f,:a,:row,:movement)")
                    .param("f", family)
                    .param("a", current.accountId())
                    .param("row", entry.getKey())
                    .param("movement", movement)
                    .update();
        }
        jdbc.sql(
                        "UPDATE import_batches SET status='CONFIRMED',confirmed_at=CURRENT_TIMESTAMP,version=version+1 WHERE family_id=:f AND id=:id")
                .param("f", family)
                .param("id", id)
                .update();
        return batches.batch(family, id);
    }

    @Transactional
    public void delete(UUID family, UUID id) {
        BatchView batch = batches.batch(family, id);
        // Anche i conti archiviati consentono la rimozione di un'importazione.
        jdbc.sql("SELECT id FROM accounts WHERE family_id=:f AND id=:a FOR UPDATE")
                .param("f", family)
                .param("a", batch.accountId())
                .query(UUID.class)
                .single();
        batches.batch(family, id);
        List<UUID> candidates = jdbc.sql("""
                SELECT DISTINCT s.movement_id FROM movement_sources s JOIN import_rows r ON r.id=s.source_row_id AND r.family_id=s.family_id
                WHERE s.family_id=:f AND r.batch_id=:id
                """)
                .param("f", family)
                .param("id", id)
                .query(UUID.class)
                .list();
        jdbc.sql("DELETE FROM import_batches WHERE family_id=:f AND id=:id")
                .param("f", family)
                .param("id", id)
                .update();
        if (!candidates.isEmpty())
            jdbc.sql("""
                DELETE FROM movements m WHERE m.family_id=:f AND m.account_id=:a AND m.id IN (:ids)
                AND NOT EXISTS(SELECT 1 FROM movement_sources s WHERE s.family_id=m.family_id AND s.movement_id=m.id)
                """)
                    .param("f", family)
                    .param("a", batch.accountId())
                    .param("ids", candidates)
                    .update();
    }
}
