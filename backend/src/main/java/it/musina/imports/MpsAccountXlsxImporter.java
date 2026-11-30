package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.util.List;
import java.util.Map;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.springframework.stereotype.Component;

@Component
public class MpsAccountXlsxImporter implements BankFileImporter, MpsXlsxSupport.Layout {
    @Override
    public ImporterView descriptor() {
        return new ImporterView(
                "mps-account-xlsx-v1",
                "MPS conto — XLSX contabile e valuta",
                "1",
                "xlsx",
                List.of(DateKind.BOOKING, DateKind.VALUE));
    }

    @Override
    public List<ParsedRow> analyze(byte[] content) {
        return MpsXlsxSupport.analyze(content, this);
    }

    @Override
    public String cause(ParsedRow row) {
        String value = row.source().get("D" + row.position());
        return value == null || value.isBlank() ? null : value;
    }

    @Override
    public Map<Integer, String> headers() {
        return Map.of(1, "DATA CONT.", 2, "DATA VAL.", 3, "CAUSALE", 4, "DESCRIZIONE", 6, "IMPORTO(€)");
    }

    @Override
    public ParsedRow parse(XSSFRow row, boolean date1904, Map<String, String> raw) {
        return new ParsedRow(
                row.getRowNum() + 1,
                "Foglio 1, riga " + (row.getRowNum() + 1),
                RowStatus.VALID,
                MpsXlsxSupport.excelDate(row.getCell(1), date1904),
                MpsXlsxSupport.excelDate(row.getCell(2), date1904),
                null,
                MpsXlsxSupport.description(row.getCell(4)),
                MpsXlsxSupport.amount(row.getCell(6)),
                "",
                raw);
    }

    @Override
    public boolean footer(XSSFRow row, Map<String, String> raw) {
        return MpsXlsxSupport.text(row.getCell(1)).isBlank()
                && MpsXlsxSupport.text(row.getCell(4)).strip().equalsIgnoreCase("Totale (€)");
    }
}
