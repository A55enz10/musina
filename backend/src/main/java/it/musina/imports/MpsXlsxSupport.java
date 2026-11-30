package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.*;

final class MpsXlsxSupport {
    static final int MAX_FILE = 5 * 1024 * 1024, MAX_ROWS = 5000;
    static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private MpsXlsxSupport() {}

    interface Layout {
        Map<Integer, String> headers();

        ParsedRow parse(XSSFRow row, boolean date1904, Map<String, String> raw);

        boolean footer(XSSFRow row, Map<String, String> raw);
    }

    static byte[] boundedWorkbook(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MAX_FILE)
            throw new ImportFailure("File vuoto o oltre il limite di 5 MiB");
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes));
                var output = new ByteArrayOutputStream();
                var normalized = new ZipOutputStream(output)) {
            // Alcuni export bancari leciti superano il rapporto di compressione predefinito POI.
            // Espansione limitata PRIMA di POI, poi contenitore senza compressione in memoria:
            // nessun limite globale disabilitato, nessuna modifica all'originale conservato.
            normalized.setLevel(Deflater.NO_COMPRESSION);
            long total = 0;
            int entries = 0;
            var names = new HashSet<String>();
            byte[] buffer = new byte[8192];
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                String name = entry.getName();
                String lower = name.toLowerCase(Locale.ROOT);
                if (++entries > 128
                        || !names.add(name)
                        || lower.contains("vbaproject")
                        || lower.contains("externallinks/")
                        || lower.contains("embeddings/")
                        || name.contains("..")) throw new ImportFailure("Componenti XLSX non supportati");
                normalized.putNextEntry(new ZipEntry(name));
                int read;
                long size = 0;
                while ((read = zip.read(buffer)) != -1) {
                    size += read;
                    total += read;
                    if (size > 10 * 1024 * 1024 || total > 20 * 1024 * 1024)
                        throw new ImportFailure("XLSX espanso oltre i limiti");
                    if ((name.equals("xl/sharedStrings.xml") && size > 2 * 1024 * 1024)
                            || (name.equals("xl/styles.xml") && size > 2 * 1024 * 1024))
                        throw new ImportFailure("Tabella testi o stili XLSX oltre i limiti");
                    normalized.write(buffer, 0, read);
                }
                normalized.closeEntry();
            }
            if (!names.contains("xl/workbook.xml")) throw new ImportFailure("File XLSX non valido");
            normalized.finish();
            return output.toByteArray();
        } catch (ImportFailure ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ImportFailure("File XLSX non leggibile");
        }
    }

    static List<ParsedRow> analyze(byte[] bytes, Layout layout) {
        byte[] bounded = boundedWorkbook(bytes);
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(bounded))) {
            if (book.getNumberOfSheets() != 1) throw new ImportFailure("Il tracciato richiede un solo foglio");
            var sheet = book.getSheetAt(0);
            if (sheet.getLastRowNum() > MAX_ROWS + 100) throw new ImportFailure("Troppe righe nel file");
            for (var row : sheet)
                for (var cell : row) {
                    if (cell.getColumnIndex() > 50 || cell.getCellType() == CellType.FORMULA)
                        throw new ImportFailure("Formule o struttura XLSX non supportate");
                    if (cell.getCellType() == CellType.STRING
                            && cell.getStringCellValue().length() > 4000)
                        throw new ImportFailure("Testo XLSX oltre il limite");
                    var hyperlink = cell.getHyperlink();
                    if (hyperlink != null) throw new ImportFailure("Collegamenti XLSX non supportati");
                }
            int header = -1;
            for (int i = 0; i <= Math.min(sheet.getLastRowNum(), 99); i++) {
                var row = sheet.getRow(i);
                if (row == null) continue;
                boolean match = layout.headers().entrySet().stream()
                        .allMatch(e -> text(row.getCell(e.getKey())).equals(e.getValue()));
                if (match) {
                    if (header != -1) throw new ImportFailure("Intestazione XLSX ambigua");
                    header = i;
                }
            }
            if (header == -1) throw new ImportFailure("Layout diverso dal tracciato selezionato");
            var result = new ArrayList<ParsedRow>();
            for (int i = header + 1; i <= sheet.getLastRowNum(); i++) {
                var row = sheet.getRow(i);
                if (row == null) continue;
                var raw = new LinkedHashMap<String, String>();
                for (var c : row) {
                    String value = text(c);
                    if (!value.isBlank()) raw.put(c.getAddress().formatAsString(), value);
                }
                if (raw.isEmpty()) continue;
                if (result.size() >= MAX_ROWS) throw new ImportFailure("Massimo 5000 righe per importazione");
                String location = "Foglio 1, riga " + (i + 1);
                if (layout.footer(row, raw)) {
                    result.add(new ParsedRow(
                            i + 1,
                            location,
                            RowStatus.INFO,
                            null,
                            null,
                            null,
                            "",
                            null,
                            "Riepilogo del file, non è un movimento né un saldo riconciliato",
                            raw));
                    continue;
                }
                try {
                    result.add(layout.parse(row, book.isDate1904(), raw));
                } catch (Exception ex) {
                    result.add(new ParsedRow(
                            i + 1,
                            location,
                            RowStatus.ERROR,
                            null,
                            null,
                            null,
                            "",
                            null,
                            "Data, descrizione o importo non validi per questo tracciato",
                            raw));
                }
            }
            if (result.isEmpty()) throw new ImportFailure("Nessuna riga dati nel tracciato");
            return List.copyOf(result);
        } catch (ImportFailure ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ImportFailure("File XLSX non leggibile o non supportato");
        }
    }

    static String text(org.apache.poi.ss.usermodel.Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return "";
        if (cell.getCellType() == CellType.STRING) return cell.getStringCellValue();
        if (cell.getCellType() == CellType.NUMERIC) return ((XSSFCell) cell).getRawValue();
        return "[tipo cella non supportato]";
    }

    static LocalDate excelDate(XSSFCell cell, boolean date1904) {
        if (cell == null || cell.getCellType() != CellType.NUMERIC) throw new IllegalArgumentException();
        if (cell.getRawValue().length() > 64) throw new IllegalArgumentException();
        int serial = new BigDecimal(cell.getRawValue()).intValueExact();
        if (serial < 1 || serial > 2957000 || (!date1904 && serial == 60)) throw new IllegalArgumentException();
        return (date1904 ? LocalDate.of(1904, 1, 1) : LocalDate.of(1899, 12, 31))
                .plusDays(!date1904 && serial > 60 ? serial - 1L : serial);
    }

    static String amount(XSSFCell cell) {
        if (cell == null || cell.getCellType() != CellType.NUMERIC) throw new IllegalArgumentException();
        return exactAmount(cell.getRawValue()).toPlainString();
    }

    static String description(XSSFCell cell) {
        if (cell == null || cell.getCellType() != CellType.STRING || text(cell).isBlank())
            throw new IllegalArgumentException();
        return text(cell).strip();
    }
}
