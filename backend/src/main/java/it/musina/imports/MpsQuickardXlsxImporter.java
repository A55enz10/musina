package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.springframework.stereotype.Component;

@Component
public class MpsQuickardXlsxImporter implements BankFileImporter, MpsXlsxSupport.Layout {
    @Override
    public boolean cardStatement() {
        return true;
    }

    @Override
    public ImporterView descriptor() {
        return new ImporterView(
                "mps-quickard-xlsx-v1",
                "MPS Quickard — XLSX data operazione",
                "1",
                "xlsx",
                List.of(DateKind.OPERATION));
    }

    @Override
    public List<ParsedRow> analyze(byte[] content) {
        return MpsXlsxSupport.analyze(content, this);
    }

    @Override
    public String merchantCategory(ParsedRow row) {
        String value = row.source().get("D" + row.position());
        return value == null || value.isBlank() ? null : value;
    }

    @Override
    public Map<Integer, String> headers() {
        return Map.of(1, "DATA OP.", 2, "DESCRIZIONE", 3, "CATEGORIA MERCEOLOGICA", 4, "IMPORTO(€)");
    }

    @Override
    public ParsedRow parse(XSSFRow row, boolean date1904, Map<String, String> raw) {
        if (row.getCell(1) == null || row.getCell(1).getCellType() != CellType.STRING)
            throw new IllegalArgumentException();
        return new ParsedRow(
                row.getRowNum() + 1,
                "Foglio 1, riga " + (row.getRowNum() + 1),
                RowStatus.VALID,
                null,
                null,
                LocalDate.parse(MpsXlsxSupport.text(row.getCell(1)), MpsXlsxSupport.DAY),
                MpsXlsxSupport.description(row.getCell(2)),
                MpsXlsxSupport.amount(row.getCell(4)),
                "",
                raw);
    }

    @Override
    public boolean footer(XSSFRow row, Map<String, String> raw) {
        return MpsXlsxSupport.text(row.getCell(1)).isBlank()
                && raw.size() == 1
                && row.getCell(4) != null
                && row.getCell(4).getCellType() == CellType.STRING
                && MpsXlsxSupport.text(row.getCell(4))
                        .strip()
                        .toUpperCase(Locale.ROOT)
                        .startsWith("TOTALE");
    }
}
