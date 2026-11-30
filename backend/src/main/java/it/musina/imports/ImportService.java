package it.musina.imports;

import static it.musina.imports.ImportModels.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.security.MessageDigest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@Transactional(readOnly = true)
public class ImportService {
    private static final String BATCH_COLUMNS = "id,account_id,importer_id,status,version,created_at,valid_rows,info_rows,error_rows";
    private final JdbcClient jdbc;
    private final ImporterRegistry registry;
    private final ObjectMapper json;
    private final MerchantResolver merchants;
    public ImportService(JdbcClient jdbc, ImporterRegistry registry, ObjectMapper json, MerchantResolver merchants) { this.jdbc = jdbc; this.registry = registry; this.json = json; this.merchants = merchants; }
    private void lockFamily(UUID family) { jdbc.sql("SELECT id FROM families WHERE id=:f FOR UPDATE").param("f", family).query(UUID.class).single(); }

    private void account(UUID family, UUID account, boolean write) {
        var archived = jdbc.sql("SELECT archived FROM accounts WHERE family_id=:f AND id=:a" + (write ? " FOR UPDATE" : ""))
                .param("f", family).param("a", account).query(Boolean.class).optional().orElseThrow(ImportService::missing);
        if (write && archived) throw conflict("Il conto è archiviato. Riattivalo per importare.");
    }
    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Risorsa non trovata nella famiglia"); }
    private static ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }

    @Transactional
    public BatchView upload(UUID family, UUID account, UUID actor, String importerId, byte[] bytes) {
        lockFamily(family);
        account(family, account, true);
        BankFileImporter importer = registry.require(importerId);
        if (bytes.length == 0 || bytes.length > MpsXlsxSupport.MAX_FILE) throw new ImportFailure("File vuoto o oltre il limite di 5 MiB");
        String digest;
        try { digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (Exception ex) { throw new IllegalStateException("SHA-256 non disponibile"); }
        var existing = jdbc.sql("SELECT id FROM import_batches WHERE family_id=:f AND account_id=:a AND file_sha256=:hash")
                .param("f", family).param("a", account).param("hash", digest).query(UUID.class).optional();
        if (existing.isPresent()) return batch(family, existing.get());
        var rows = importer.analyze(bytes);
        int valid = (int) rows.stream().filter(r -> r.status() == RowStatus.VALID).count();
        int info = (int) rows.stream().filter(r -> r.status() == RowStatus.INFO).count();
        var dates = rows.stream().filter(r -> r.status() == RowStatus.VALID).flatMap(r -> r.dates().stream()).sorted().toList();
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO import_batches(id,family_id,account_id,created_by,importer_id,parser_version,file_sha256,
                    original_content,status,valid_rows,info_rows,error_rows,first_date,last_date)
                VALUES (:id,:f,:a,:actor,:importer,:parser,:hash,:bytes,'PREVIEW',:valid,:info,:errors,:first,:last)
                """).param("id", id).param("f", family).param("a", account).param("actor", actor)
                .param("importer", importerId).param("parser", importer.descriptor().version()).param("hash", digest)
                .param("bytes", bytes).param("valid", valid).param("info", info).param("errors", rows.size() - valid - info)
                .param("first", dates.isEmpty() ? null : dates.getFirst(), java.sql.Types.DATE)
                .param("last", dates.isEmpty() ? null : dates.getLast(), java.sql.Types.DATE).update();
        var resolution = merchants.forFamily(family);
        for (var row : rows) {
            var decision = BankCategoryPolicy.decide(importer.cause(row), row.description(), null, importer.cardStatement());
            String merchant = row.status() == RowStatus.VALID && decision.refinementRequired() ? MerchantResolver.key(row.description()) : null;
            UUID category = row.status() == RowStatus.VALID && decision.refinementRequired() ? resolution.resolve(merchant, row.description()) : null;
            jdbc.sql("""
                INSERT INTO import_rows(id,family_id,account_id,batch_id,source_position,payload,merchant_key,category_id)
                VALUES (:id,:f,:a,:batch,:pos,CAST(:payload AS jsonb),:merchant,:category)
                """).param("id", UUID.randomUUID()).param("f", family).param("a", account).param("batch", id)
                .param("pos", row.position()).param("payload", json.writeValueAsString(row))
                .param("merchant", merchant, java.sql.Types.VARCHAR).param("category", category, java.sql.Types.OTHER).update();
        }
        return batch(family, id);
    }

    public List<BatchView> list(UUID family, UUID account) {
        if (account != null) account(family, account, false);
        return jdbc.sql("SELECT " + BATCH_COLUMNS + " FROM import_batches WHERE family_id=:f" + (account == null ? "" : " AND account_id=:a") + " ORDER BY created_at DESC,id")
                .params(account == null ? Map.of("f", family) : Map.of("f", family, "a", account))
                .query((rs, index) -> view(rs, List.of())).list();
    }
    public BatchView batch(UUID family, UUID id) {
        var rows = jdbc.sql("SELECT payload::text FROM import_rows WHERE family_id=:f AND batch_id=:id ORDER BY source_position")
                .param("f", family).param("id", id).query(String.class).list().stream().map(value -> json.readValue(value, ParsedRow.class)).toList();
        return jdbc.sql("SELECT " + BATCH_COLUMNS + " FROM import_batches WHERE family_id=:f AND id=:id")
                .param("f", family).param("id", id).query((rs, index) -> view(rs, rows)).optional().orElseThrow(ImportService::missing);
    }
    private BatchView view(ResultSet rs, List<ParsedRow> rows) throws SQLException {
        return new BatchView(rs.getObject("id", UUID.class), rs.getObject("account_id", UUID.class), rs.getString("importer_id"),
                rs.getString("status"), rs.getInt("version"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getInt("valid_rows"), rs.getInt("info_rows"), rs.getInt("error_rows"), rows);
    }
    public Original original(UUID family, UUID id) {
        return jdbc.sql("SELECT original_content,importer_id FROM import_batches WHERE family_id=:f AND id=:id")
                .param("f", family).param("id", id).query((rs, row) -> new Original(rs.getBytes("original_content"), registry.require(rs.getString("importer_id")).descriptor().extension()))
                .optional().orElseThrow(ImportService::missing);
    }

    @Transactional
    public BatchView confirm(UUID family, UUID id, ConfirmInput input) {
        lockFamily(family);
        var initial = batch(family, id);
        account(family, initial.accountId(), true);
        var current = batch(family, id); // Rilettura dopo il lock: retry e conferme concorrenti convergono.
        if (current.status().equals("CONFIRMED")) return current;
        if (!Boolean.TRUE.equals(input.accountConfirmed())) throw new ImportFailure("Confermare che il file appartiene al conto selezionato");
        if (input.version() != current.version()) throw conflict("Anteprima non aggiornata: ricaricare l'importazione.");
        if (current.errorRows() > 0 || current.validRows() == 0) throw conflict("L'intera importazione è bloccata: correggere gli errori nel file e caricarlo di nuovo.");
        if (input.categoriesRequired() && rowCategories(family, id).stream().anyMatch(row -> row.refinementRequired() && row.categoryId() == null))
            throw conflict("Completa la categorizzazione di ogni riga prima di confermare.");
        boolean blocked = jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM import_batches old JOIN import_batches candidate ON candidate.id=:id AND candidate.family_id=old.family_id
                  WHERE old.family_id=:f AND old.account_id=candidate.account_id AND old.status='CONFIRMED'
                    AND (old.importer_id <> candidate.importer_id OR
                         (old.first_date <= candidate.last_date AND old.last_date >= candidate.first_date)))
                """).param("id", id).param("f", family).query(Boolean.class).single();
        if (blocked) throw conflict("Sovrapposizione o tracciato diverso da importazioni già confermate: serve un confronto esplicito. Nessun movimento aggiunto.");
        var stored = jdbc.sql("SELECT id,payload::text FROM import_rows WHERE family_id=:f AND batch_id=:id ORDER BY source_position")
                .param("f", family).param("id", id).query((rs, index) -> Map.entry(rs.getObject("id", UUID.class), json.readValue(rs.getString("payload"), ParsedRow.class))).list();
        for (var entry : stored) {
            ParsedRow row = entry.getValue(); if (row.status() != RowStatus.VALID) continue;
            UUID movement = UUID.randomUUID();
            jdbc.sql("""
                    INSERT INTO movements(id,family_id,account_id,booking_date,value_date,operation_date,description,amount,
                        merchant_category_id,merchant_category_updated_at,merchant_category_updated_by,category_automatic)
                    SELECT :id,:f,:a,:booking,:value,:operation,:description,:amount,
                        c.id,CASE WHEN c.id IS NOT NULL THEN CURRENT_TIMESTAMP END,
                        CASE WHEN c.id IS NOT NULL THEN coalesce(r.category_updated_by,b.created_by) END,c.id IS NOT NULL AND NOT r.category_manual
                    FROM import_rows r JOIN import_batches b ON b.family_id=r.family_id AND b.id=r.batch_id
                    LEFT JOIN merchant_categories c ON c.family_id=r.family_id AND c.id=r.category_id AND NOT c.archived
                    WHERE r.family_id=:f AND r.id=:row
                    """).param("id", movement).param("f", family).param("a", current.accountId())
                    .param("row", entry.getKey())
                    .param("booking", row.bookingDate(), java.sql.Types.DATE).param("value", row.valueDate(), java.sql.Types.DATE)
                    .param("operation", row.operationDate(), java.sql.Types.DATE).param("description", row.description())
                    .param("amount", exactAmount(row.amount())).update();
            jdbc.sql("INSERT INTO movement_sources(family_id,account_id,source_row_id,movement_id) VALUES (:f,:a,:row,:movement)")
                    .param("f", family).param("a", current.accountId()).param("row", entry.getKey()).param("movement", movement).update();
        }
        jdbc.sql("UPDATE import_batches SET status='CONFIRMED',confirmed_at=CURRENT_TIMESTAMP,version=version+1 WHERE family_id=:f AND id=:id")
                .param("f", family).param("id", id).update();
        return batch(family, id);
    }

    @Transactional
    public void delete(UUID family, UUID id) {
        BatchView batch = batch(family, id);
        // Anche i conti archiviati consentono la rimozione di un'importazione.
        jdbc.sql("SELECT id FROM accounts WHERE family_id=:f AND id=:a FOR UPDATE").param("f", family).param("a", batch.accountId()).query(UUID.class).single();
        batch(family, id);
        List<UUID> candidates = jdbc.sql("""
                SELECT DISTINCT s.movement_id FROM movement_sources s JOIN import_rows r ON r.id=s.source_row_id AND r.family_id=s.family_id
                WHERE s.family_id=:f AND r.batch_id=:id
                """).param("f", family).param("id", id).query(UUID.class).list();
        jdbc.sql("DELETE FROM import_batches WHERE family_id=:f AND id=:id").param("f", family).param("id", id).update();
        if (!candidates.isEmpty()) jdbc.sql("""
                DELETE FROM movements m WHERE m.family_id=:f AND m.account_id=:a AND m.id IN (:ids)
                AND NOT EXISTS(SELECT 1 FROM movement_sources s WHERE s.family_id=m.family_id AND s.movement_id=m.id)
                """).param("f", family).param("a", batch.accountId()).param("ids", candidates).update();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountActivityPage activity(UUID family, UUID account, MovementDirection direction, int page, int size) {
        return activity(family, account, direction, page, size, null, null, null);
    }

    @Transactional
    public void classify(UUID family, UUID account, UUID movement, UUID actor, OperationTypeInput input) {
        if (input == null || input.version() == null || input.version() < 0 || !input.isChoiceValid())
            throw new ImportFailure("Scegli un tipo oppure il riconoscimento automatico con una versione valida");
        // Anche i conti archiviati restano classificabili; stesso lock di import e cancellazione.
        jdbc.sql("SELECT id FROM accounts WHERE family_id=:f AND id=:a FOR UPDATE")
                .param("f", family).param("a", account).query(UUID.class).optional().orElseThrow(ImportService::missing);
        int changed = jdbc.sql("""
                UPDATE movements SET manual_operation_type=:type, operation_type_version=operation_type_version+1,
                    operation_type_updated_at=CURRENT_TIMESTAMP, operation_type_updated_by=:actor
                WHERE family_id=:f AND account_id=:a AND id=:id AND operation_type_version=:version
                """).param("f", family).param("a", account).param("id", movement).param("actor", actor)
                .param("version", input.version())
                .param("type", input.automatic() ? null : input.operationType().name(), java.sql.Types.VARCHAR).update();
        if (changed == 0) {
            boolean exists = jdbc.sql("SELECT EXISTS(SELECT 1 FROM movements WHERE family_id=:f AND account_id=:a AND id=:id)")
                    .param("f", family).param("a", account).param("id", movement).query(Boolean.class).single();
            if (!exists) throw missing();
            throw conflict("Il movimento è stato modificato. Aggiorna i movimenti e riapri la classificazione.");
        }
    }

    @Transactional
    public void categorize(UUID family, UUID account, UUID movement, UUID actor, MerchantCategoryAssignment input) {
        if (input == null || input.version() == null || input.version() < 0) throw new ImportFailure("Versione categoria non valida");
        jdbc.sql("SELECT id FROM families WHERE id=:f FOR UPDATE").param("f", family).query(UUID.class).single();
        jdbc.sql("SELECT id FROM accounts WHERE family_id=:f AND id=:a FOR UPDATE")
                .param("f", family).param("a", account).query(UUID.class).optional().orElseThrow(ImportService::missing);
        String description = jdbc.sql("SELECT description FROM movements WHERE family_id=:f AND account_id=:a AND id=:id")
                .param("f", family).param("a", account).param("id", movement).query(String.class).optional().orElseThrow(ImportService::missing);
        if (input.categoryId() != null) {
            requireCategory(family, input.categoryId());
            boolean selectable = jdbc.sql("""
                    SELECT NOT c.archived OR EXISTS(SELECT 1 FROM movements m WHERE m.family_id=:f AND m.account_id=:a AND m.id=:movement AND m.merchant_category_id=c.id)
                    FROM merchant_categories c WHERE c.family_id=:f AND c.id=:category
                    """).param("f", family).param("a", account).param("movement", movement).param("category", input.categoryId()).query(Boolean.class).single();
            if (!selectable) throw conflict("Categoria rimossa dal dizionario: scegli una categoria disponibile.");

        }
        int changed = jdbc.sql("""
                UPDATE movements SET merchant_category_id=:category,merchant_category_version=merchant_category_version+1,
                    merchant_category_updated_at=CURRENT_TIMESTAMP,merchant_category_updated_by=:actor,category_automatic=false
                WHERE family_id=:f AND account_id=:a AND id=:id AND merchant_category_version=:version
                """).param("f", family).param("a", account).param("id", movement).param("actor", actor)
                .param("version", input.version()).param("category", input.categoryId(), java.sql.Types.OTHER).update();
        if (changed == 0) throw conflict("La categoria del movimento è stata modificata. Aggiorna i movimenti e riapri la categorizzazione.");
        if (input.rememberMerchant()) merchants.remember(family, actor, MerchantResolver.key(description), input.categoryId());
    }

    public List<RowCategory> rowCategories(UUID family, UUID batchId) {
        var batch = batch(family, batchId);
        var importer = registry.require(batch.importerId());
        return jdbc.sql("""
                SELECT r.source_position,r.payload::text,r.merchant_key,c.id AS category_id,c.name,r.category_version,r.category_manual
                FROM import_rows r LEFT JOIN merchant_categories c ON c.family_id=r.family_id AND c.id=r.category_id AND NOT c.archived
                WHERE r.family_id=:f AND r.batch_id=:b ORDER BY r.source_position
                """).param("f", family).param("b", batchId).query((rs, index) -> {
                    ParsedRow parsed = json.readValue(rs.getString("payload"), ParsedRow.class);
                    var decision = BankCategoryPolicy.decide(importer.cause(parsed), parsed.description(), null, importer.cardStatement());
                    UUID category = rs.getObject("category_id", UUID.class);
                    boolean manual = rs.getBoolean("category_manual");
                    if (!manual && !decision.refinementRequired()) category = null;
                    return new RowCategory(rs.getInt("source_position"), parsed, decision.refinementRequired() ? MerchantResolver.key(parsed.description()) : null,
                        category, category == null ? decision.baseCategory() : rs.getString("name"), rs.getInt("category_version"), !manual || category == null, decision.refinementRequired());
                })
                .list().stream().filter(item -> item.row().status() == RowStatus.VALID).toList();
    }

    private static boolean similarMerchant(String first, String second) {
        first = MerchantResolver.key(first); second = MerchantResolver.key(second);
        return first != null && second != null && (first.equals(second) || MerchantSimilarity.score(first, second) >= 880);
    }
    private List<RowCategory> similarRows(UUID family, UUID batchId, int position, String keywords) {
        String words = MerchantKeywords.normalize(keywords);
        if (!batch(family, batchId).status().equals("PREVIEW")) throw conflict("Importazione già confermata: usa i movimenti del conto.");
        var rows = rowCategories(family, batchId);
        var current = rows.stream().filter(row -> row.position() == position).findFirst().orElseThrow(ImportService::missing);
        if (words != null && !MerchantKeywords.matches(current.row().description(), words)) return List.of();
        var manual = new HashSet<>(jdbc.sql("SELECT source_position FROM import_rows WHERE family_id=:f AND batch_id=:b AND category_manual")
                .param("f", family).param("b", batchId).query(Integer.class).list());
        return rows.stream().filter(row -> row.position() == position || !manual.contains(row.position()) && row.refinementRequired()
                && (words != null ? MerchantKeywords.matches(row.row().description(), words) : similarMerchant(current.merchant(), row.merchant()))).toList();
    }
    public SimilarOccurrences similarRowOccurrences(UUID family, UUID batchId, int position) {
        return similarRowOccurrences(family, batchId, position, null);
    }
    public SimilarOccurrences similarRowOccurrences(UUID family, UUID batchId, int position, String keywords) {
        return new SimilarOccurrences(similarRows(family, batchId, position, keywords).size());
    }
    @Transactional
    public SimilarOccurrences categorizeSimilarRows(UUID family, UUID batchId, int position, UUID actor, BulkCategoryAssignment input) {
        lockFamily(family);
        var batch = batch(family, batchId); account(family, batch.accountId(), true);
        var matches = similarRows(family, batchId, position, input.keywords());
        if (input.expectedCount() == null || input.expectedCount() != matches.size()) throw conflict("Le occorrenze sono cambiate. Riapri la categorizzazione.");
        var current = matches.stream().filter(row -> row.position() == position).findFirst().orElseThrow();
        if (input.categoryId() == null) throw new ImportFailure("Scegli una categoria per le occorrenze simili");
        categorizeRow(family, batchId, position, actor, new MerchantCategoryAssignment(input.version(), input.categoryId(), false));
        var others = matches.stream().map(RowCategory::position).filter(value -> value != position).toList();
        if (!others.isEmpty()) jdbc.sql("""
                UPDATE import_rows SET category_id=:c,category_version=category_version+1,category_manual=true,category_updated_by=:u
                WHERE family_id=:f AND batch_id=:b AND source_position IN (:positions) AND NOT category_manual
                """).param("f", family).param("b", batchId).param("positions", others).param("c", input.categoryId()).param("u", actor).update();
        if (MerchantKeywords.normalize(input.keywords()) != null) merchants.rememberKeywords(family, actor, input.keywords(), input.categoryId());
        else merchants.remember(family, actor, current.merchant(), input.categoryId());
        return new SimilarOccurrences(matches.size());
    }

    @Transactional
    public void categorizeRow(UUID family, UUID batchId, int position, UUID actor, MerchantCategoryAssignment input) {
        lockFamily(family);
        var batch = batch(family, batchId); account(family, batch.accountId(), true);
        if (!batch.status().equals("PREVIEW")) throw conflict("Importazione già confermata: modifica la categoria sul movimento.");
        if (input.version() == null || input.version() < 0) throw new ImportFailure("Versione categoria non valida");
        if (input.categoryId() != null && !jdbc.sql("SELECT EXISTS(SELECT 1 FROM merchant_categories WHERE family_id=:f AND id=:c AND NOT archived)")
                .param("f", family).param("c", input.categoryId()).query(Boolean.class).single()) throw missing();
        var row = rowCategories(family, batchId).stream().filter(item -> item.position() == position).findFirst().orElseThrow(ImportService::missing);
        int changed = jdbc.sql("""
                UPDATE import_rows SET category_id=:c,category_version=category_version+1,category_manual=true,category_updated_by=:u
                WHERE family_id=:f AND batch_id=:b AND source_position=:p AND category_version=:v
                """).param("f", family).param("b", batchId).param("p", position).param("v", input.version()).param("u", actor)
                .param("c", input.categoryId(), java.sql.Types.OTHER).update();
        if (changed == 0) throw conflict("Riga modificata: aggiorna l'anteprima.");
        if (input.rememberMerchant() && input.categoryId() != null && row.merchant() != null) {
            merchants.remember(family, actor, row.merchant(), input.categoryId());
            resolvePreviewRows(family, batchId, actor);
        }
    }

    @Transactional
    public List<RowCategory> resolvePreview(UUID family, UUID batchId, UUID actor) {
        lockFamily(family);
        var batch = batch(family, batchId); account(family, batch.accountId(), true);
        if (!batch.status().equals("PREVIEW")) throw conflict("Importazione già confermata: lo storico non viene riclassificato.");
        resolvePreviewRows(family, batchId, actor);
        return rowCategories(family, batchId);
    }
    private void resolvePreviewRows(UUID family, UUID batchId, UUID actor) {
        var resolution = merchants.forFamily(family);
        for (var row : rowCategories(family, batchId)) {
            if (!row.automatic()) continue;
            String merchant = row.refinementRequired() ? MerchantResolver.key(row.row().description()) : null;
            UUID category = row.refinementRequired() ? resolution.resolve(merchant, row.row().description()) : null;
            jdbc.sql("""
                    UPDATE import_rows SET category_id=:c,merchant_key=:key,category_version=category_version+1,category_updated_by=:u
                    WHERE family_id=:f AND batch_id=:b AND source_position=:p AND NOT category_manual
                    AND (category_id IS DISTINCT FROM :c OR merchant_key IS DISTINCT FROM :key)
                    """).param("f", family).param("b", batchId).param("p", row.position()).param("u", actor)
                    .param("key", merchant, java.sql.Types.VARCHAR).param("c", category, java.sql.Types.OTHER).update();
        }
    }

    private void requireCategory(UUID family, UUID category) {
        if (!jdbc.sql("SELECT EXISTS(SELECT 1 FROM merchant_categories WHERE family_id=:f AND id=:id)")
                .param("f", family).param("id", category).query(Boolean.class).single()) throw missing();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountActivityPage activity(UUID family, UUID account, MovementDirection direction, int page, int size,
                                       DateKind dateKind, LocalDate from, LocalDate to) {
        return activity(family, account, direction, page, size, dateKind, from, to, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountActivityPage activity(UUID family, UUID account, MovementDirection direction, int page, int size,
                                       DateKind dateKind, LocalDate from, LocalDate to, BankOperationType operationType) {
        return activity(family, account, direction, page, size, dateKind, from, to, operationType, null, false);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountActivityPage activity(UUID family, UUID account, MovementDirection direction, int page, int size,
                                       DateKind dateKind, LocalDate from, LocalDate to, BankOperationType operationType,
                                       UUID merchantCategoryId, boolean uncategorized) {
        return activity(family, account, direction, page, size, dateKind, from, to, operationType, merchantCategoryId, uncategorized, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountActivityPage activity(UUID family, UUID account, MovementDirection direction, int page, int size,
                                       DateKind dateKind, LocalDate from, LocalDate to, BankOperationType operationType,
                                       UUID merchantCategoryId, boolean uncategorized, String baseCategory) {
        account(family, account, false);
        if (merchantCategoryId != null && uncategorized) throw new ImportFailure("Scegli una categoria oppure i movimenti da categorizzare");
        if (baseCategory != null && (baseCategory.isBlank() || baseCategory.length() > 120 || merchantCategoryId != null || uncategorized))
            throw new ImportFailure("Filtro categoria di base non valido");
        if (merchantCategoryId != null) requireCategory(family, merchantCategoryId);
        if (page < 0 || page > 100000 || size < 1 || size > 200 || direction == null) throw new ImportFailure("Filtri o pagina non validi");
        if ((from == null) != (to == null) || from != null && (dateKind == null || from.isAfter(to) || from.getYear() < 1 || to.getYear() > 9999))
            throw new ImportFailure("Intervallo di date non valido");
        String date = dateKind == null ? "COALESCE(m.booking_date,m.operation_date,m.value_date)" : switch (dateKind) {
            case BOOKING -> "m.booking_date"; case VALUE -> "m.value_date"; case OPERATION -> "m.operation_date";
        };
        String where = " WHERE m.family_id=:f AND m.account_id=:a" + switch (direction) {
            case ALL -> ""; case INCOMING -> " AND m.amount > 0"; case OUTGOING -> " AND m.amount < 0";
        };
        var params = new HashMap<String, Object>(); params.put("f", family); params.put("a", account);
        if (dateKind != null) where += " AND " + date + " IS NOT NULL";
        if (from != null) { where += " AND " + date + " BETWEEN :from AND :to"; params.put("from", from); params.put("to", to); }
        boolean classifyFilter = operationType != null || merchantCategoryId != null || uncategorized || baseCategory != null;
        long total = !classifyFilter ? jdbc.sql("SELECT count(*) FROM movements m" + where).params(params).query(Long.class).single() : 0;
        if (!classifyFilter) { params.put("limit", size); params.put("offset", (long) page * size); }
        var items = jdbc.sql("""
                SELECT m.*,
                """ + date + " AS activity_date, source.payload, source.importer_id, category.name AS merchant_category_name FROM movements m " + """
                LEFT JOIN merchant_categories category ON category.family_id=m.family_id AND category.id=m.merchant_category_id
                LEFT JOIN LATERAL (
                    SELECT r.payload::text AS payload, b.importer_id FROM movement_sources s
                    JOIN import_rows r ON r.family_id=s.family_id AND r.account_id=s.account_id AND r.id=s.source_row_id
                    JOIN import_batches b ON b.family_id=r.family_id AND b.account_id=r.account_id AND b.id=r.batch_id
                    WHERE s.family_id=m.family_id AND s.account_id=m.account_id AND s.movement_id=m.id
                    ORDER BY r.batch_id,r.source_position,r.id LIMIT 1
                ) source ON true
                """ + where + " ORDER BY " + date + " DESC,m.id" + (!classifyFilter ? " LIMIT :limit OFFSET :offset" : ""))
                .params(params)
                .query((rs, row) -> {
                    LocalDate booking = rs.getObject("booking_date", LocalDate.class), operation = rs.getObject("operation_date", LocalDate.class);
                    LocalDate displayedDate = rs.getObject("activity_date", LocalDate.class);
                    DateKind kind = dateKind != null ? dateKind : booking != null ? DateKind.BOOKING : operation != null ? DateKind.OPERATION : DateKind.VALUE;
                    String payload = rs.getString("payload");
                    ParsedRow parsed = payload == null ? null : json.readValue(payload, ParsedRow.class);
                    BankFileImporter parser = parsed == null ? null : registry.require(rs.getString("importer_id"));
                    String cause = parser == null ? null : parser.cause(parsed);
                    String manual = rs.getString("manual_operation_type");
                    BankOperationType manualType = manual == null ? null : BankOperationType.valueOf(manual);
                    var category = BankCategoryPolicy.classify(cause, rs.getString("description"), manualType, parser != null && parser.cardStatement(),
                        rs.getObject("merchant_category_id", UUID.class), rs.getString("merchant_category_name"), rs.getBoolean("category_automatic"));
                    return new AccountActivityItem(rs.getObject("id", UUID.class), displayedDate, kind,
                            rs.getBigDecimal("amount").toPlainString(), rs.getString("currency"), cause, rs.getString("description"),
                            manualType != null ? manualType : BankOperationType.recognize(cause, rs.getString("description")),
                            manualType != null ? OperationTypeSource.MANUAL : OperationTypeSource.AUTOMATIC,
                            rs.getInt("operation_type_version"), manualType, category.categoryId(),
                            category.name(), rs.getInt("merchant_category_version"), parser == null ? null : parser.merchantCategory(parsed),
                            category.refinementRequired() ? MerchantResolver.key(rs.getString("description")) : null, category.automatic(), category.baseCategory(), category.refinementRequired());
                }).list();
        if (classifyFilter) {
            // Il riconoscimento usa le stesse regole della torta, prima della paginazione.
            var matching = items.stream().filter(item -> (operationType == null || item.operationType() == operationType)
                && (merchantCategoryId == null || merchantCategoryId.equals(item.merchantCategoryId()))
                && (!uncategorized || item.merchantCategoryId() == null && item.baseCategory() == null)
                && (baseCategory == null || baseCategory.equals(item.baseCategory()))).toList();
            int start = (int) Math.min((long) page * size, matching.size());
            return new AccountActivityPage(matching.subList(start, Math.min(start + size, matching.size())), matching.size(), page, size);
        }
        return new AccountActivityPage(items, total, page, size);
    }

    private List<AccountActivityItem> similarMovements(UUID family, UUID account, UUID movement, String keywords) {
        String words = MerchantKeywords.normalize(keywords);
        var all = new ArrayList<AccountActivityItem>();
        for (int page = 0; ; page++) {
            var result = activity(family, account, MovementDirection.ALL, page, 200);
            all.addAll(result.items()); if (all.size() >= result.total()) break;
        }
        var current = all.stream().filter(item -> item.id().equals(movement)).findFirst().orElseThrow(ImportService::missing);
        if (words != null && !MerchantKeywords.matches(current.description(), words)) return List.of();
        return all.stream().filter(item -> item.id().equals(movement) || item.refinementRequired()
                && (item.merchantCategoryId() == null || item.categoryAutomatic())
                && (words != null ? MerchantKeywords.matches(item.description(), words) : similarMerchant(current.merchant(), item.merchant()))).toList();
    }
    public SimilarOccurrences similarMovementOccurrences(UUID family, UUID account, UUID movement) {
        return similarMovementOccurrences(family, account, movement, null);
    }
    public SimilarOccurrences similarMovementOccurrences(UUID family, UUID account, UUID movement, String keywords) {
        return new SimilarOccurrences(similarMovements(family, account, movement, keywords).size());
    }
    @Transactional
    public SimilarOccurrences categorizeSimilarMovements(UUID family, UUID account, UUID movement, UUID actor, BulkCategoryAssignment input) {
        lockFamily(family);
        jdbc.sql("SELECT id FROM accounts WHERE family_id=:f AND id=:a FOR UPDATE").param("f", family).param("a", account).query(UUID.class).optional().orElseThrow(ImportService::missing);
        var matches = similarMovements(family, account, movement, input.keywords());
        if (input.expectedCount() == null || input.expectedCount() != matches.size()) throw conflict("Le occorrenze sono cambiate. Riapri la categorizzazione.");
        if (input.categoryId() == null) throw new ImportFailure("Scegli una categoria per le occorrenze simili");
        var current = matches.stream().filter(item -> item.id().equals(movement)).findFirst().orElseThrow();
        categorize(family, account, movement, actor, new MerchantCategoryAssignment(input.version(), input.categoryId(), false));
        var others = matches.stream().map(AccountActivityItem::id).filter(id -> !id.equals(movement)).toList();
        if (!others.isEmpty()) jdbc.sql("""
                UPDATE movements SET merchant_category_id=:c,merchant_category_version=merchant_category_version+1,
                    merchant_category_updated_at=CURRENT_TIMESTAMP,merchant_category_updated_by=:u,category_automatic=false
                WHERE family_id=:f AND account_id=:a AND id IN (:ids) AND (merchant_category_id IS NULL OR category_automatic)
                """).param("f", family).param("a", account).param("ids", others).param("c", input.categoryId()).param("u", actor).update();
        if (MerchantKeywords.normalize(input.keywords()) != null) merchants.rememberKeywords(family, actor, input.keywords(), input.categoryId());
        else merchants.remember(family, actor, current.merchant(), input.categoryId());
        return new SimilarOccurrences(matches.size());
    }

    public MovementPage movements(UUID family, UUID account, DateKind kind, LocalDate from, LocalDate to, UUID importId, int page, int size) {
        account(family, account, false);
        if (page < 0 || page > 100000 || size < 1 || size > 200 || (from != null && to != null && from.isAfter(to))) throw new ImportFailure("Filtri o pagina non validi");
        if (importId != null && !batch(family, importId).accountId().equals(account)) throw missing();
        String date = switch (kind) { case BOOKING -> "m.booking_date"; case VALUE -> "m.value_date"; case OPERATION -> "m.operation_date"; };
        String base = """
                FROM movements m LEFT JOIN LATERAL (
                    SELECT r.payload::text AS payload,b.importer_id FROM movement_sources s
                    JOIN import_rows r ON r.id=s.source_row_id AND r.family_id=s.family_id AND r.account_id=s.account_id
                    JOIN import_batches b ON b.family_id=r.family_id AND b.id=r.batch_id AND b.account_id=r.account_id
                    WHERE s.family_id=m.family_id AND s.account_id=m.account_id AND s.movement_id=m.id
                    ORDER BY r.batch_id,r.source_position,r.id LIMIT 1
                ) source ON true WHERE m.family_id=:f AND m.account_id=:a
                """;
        var params = new HashMap<String, Object>(); params.put("f", family); params.put("a", account);
        if (importId != null) { base += " AND EXISTS(SELECT 1 FROM movement_sources s JOIN import_rows r ON r.id=s.source_row_id AND r.family_id=s.family_id WHERE s.family_id=m.family_id AND s.movement_id=m.id AND r.batch_id=:batch)"; params.put("batch", importId); }
        long missing = jdbc.sql("SELECT count(*)" + base + " AND " + date + " IS NULL").params(params).query(Long.class).single();
        String filtered = base + " AND " + date + " IS NOT NULL";
        if (from != null) { filtered += " AND " + date + ">=:from"; params.put("from", from); }
        if (to != null) { filtered += " AND " + date + "<=:to"; params.put("to", to); }
        long total = jdbc.sql("SELECT count(*)" + filtered).params(params).query(Long.class).single();
        var items = jdbc.sql("""
                SELECT m.*, source.payload,source.importer_id,(SELECT c.name FROM merchant_categories c WHERE c.family_id=m.family_id AND c.id=m.merchant_category_id) AS category_name,
                (SELECT r.batch_id FROM movement_sources s JOIN import_rows r ON r.id=s.source_row_id AND r.family_id=s.family_id
                 WHERE s.family_id=m.family_id AND s.movement_id=m.id ORDER BY r.batch_id LIMIT 1) AS import_id
                """ + filtered + " ORDER BY " + date + " DESC,m.id LIMIT :limit OFFSET :offset")
                .params(params).param("limit", size).param("offset", (long) page * size)
                .query((rs, row) -> {
                    String payload = rs.getString("payload");
                    var importer = payload == null ? null : registry.require(rs.getString("importer_id"));
                    String cause = importer == null ? null : importer.cause(json.readValue(payload, ParsedRow.class));
                    String manual = rs.getString("manual_operation_type");
                    var category = BankCategoryPolicy.classify(cause, rs.getString("description"), manual == null ? null : BankOperationType.valueOf(manual), importer != null && importer.cardStatement(),
                        rs.getObject("merchant_category_id", UUID.class), rs.getString("category_name"), rs.getBoolean("category_automatic"));
                    return new MovementView(rs.getObject("id", UUID.class), rs.getObject("booking_date", LocalDate.class), rs.getObject("value_date", LocalDate.class),
                        rs.getObject("operation_date", LocalDate.class), rs.getString("description"), rs.getBigDecimal("amount").toPlainString(),
                        rs.getString("currency"), category.name() == null ? "Da categorizzare" : category.name(), rs.getObject("import_id", UUID.class));
                }).list();
        return new MovementPage(items, total, missing, page, size);
    }
}
