package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Lettura dei batch con le righe sorgenti, limitata alla famiglia. */
@Component
public class ImportBatchReader {
    private static final String BATCH_COLUMNS =
            "id,account_id,importer_id,status,version,created_at,valid_rows,info_rows,error_rows";

    public List<BatchView> list(UUID family, UUID account) {
        if (account != null) guard.account(family, account, false);
        return jdbc.sql("SELECT " + BATCH_COLUMNS + " FROM import_batches WHERE family_id=:f"
                        + (account == null ? "" : " AND account_id=:a") + " ORDER BY created_at DESC,id")
                .params(account == null ? Map.of("f", family) : Map.of("f", family, "a", account))
                .query((rs, index) -> view(rs, List.of()))
                .list();
    }

    public BatchView batch(UUID family, UUID id) {
        var rows = jdbc
                .sql(
                        "SELECT payload::text FROM import_rows WHERE family_id=:f AND batch_id=:id ORDER BY source_position")
                .param("f", family)
                .param("id", id)
                .query(String.class)
                .list()
                .stream()
                .map(value -> json.readValue(value, ParsedRow.class))
                .toList();
        return jdbc.sql("SELECT " + BATCH_COLUMNS + " FROM import_batches WHERE family_id=:f AND id=:id")
                .param("f", family)
                .param("id", id)
                .query((rs, index) -> view(rs, rows))
                .optional()
                .orElseThrow(FamilyGuard::missing);
    }

    private BatchView view(ResultSet rs, List<ParsedRow> rows) throws SQLException {
        return new BatchView(
                rs.getObject("id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getString("importer_id"),
                rs.getString("status"),
                rs.getInt("version"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getInt("valid_rows"),
                rs.getInt("info_rows"),
                rs.getInt("error_rows"),
                rows);
    }

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final FamilyGuard guard;

    public ImportBatchReader(JdbcClient jdbc, ObjectMapper json, FamilyGuard guard) {
        this.jdbc = jdbc;
        this.json = json;
        this.guard = guard;
    }
}
