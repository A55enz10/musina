package it.musina.imports;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.apache.poi.xssf.usermodel.*;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;

public final class SyntheticStatements {
    private SyntheticStatements() {}

    public static byte[] xlsx(boolean accounting, LocalDate day, String... amounts) {
        try (var book = new XSSFWorkbook();
                var out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("Sintetico");
            var header = sheet.createRow(accounting ? 18 : 14);
            String[] labels = accounting
                    ? new String[] {"DATA CONT.", "DATA VAL.", "CAUSALE", "DESCRIZIONE", "", "IMPORTO(€)"}
                    : new String[] {"DATA OP.", "DESCRIZIONE", "CATEGORIA MERCEOLOGICA", "IMPORTO(€)"};
            for (int i = 0; i < labels.length; i++) header.createCell(i + 1).setCellValue(labels[i]);
            for (int index = 0; index < amounts.length; index++) {
                var row = sheet.createRow(header.getRowNum() + index + 1);
                if (accounting) {
                    long serial = ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), day);
                    raw(row.createCell(1), String.valueOf(serial));
                    raw(row.createCell(2), String.valueOf(serial - 1));
                    row.createCell(3).setCellValue("Causale sintetica");
                    row.createCell(4).setCellValue("Operazione sintetica");
                    row.createCell(5).setCellValue(" ");
                    raw(row.createCell(6), amounts[index]);
                } else {
                    row.createCell(1).setCellValue(day.format(MpsXlsxSupport.DAY));
                    row.createCell(2).setCellValue("Operazione carta sintetica");
                    row.createCell(3).setCellValue("0000");
                    raw(row.createCell(4), amounts[index]);
                }
            }
            var footer = sheet.createRow(header.getRowNum() + amounts.length + 1);
            if (accounting) {
                footer.createCell(4).setCellValue("Totale (€)");
                raw(footer.createCell(6), "0.00");
            } else footer.createCell(4).setCellValue("Totale sintetico: 0,00");
            book.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Creazione fixture sintetica fallita", ex);
        }
    }

    public static void raw(XSSFCell cell, String value) {
        cell.getCTCell().setT(STCellType.N);
        cell.getCTCell().setV(value);
    }

    public static byte[] qif(String date, String... amounts) {
        StringBuilder text = new StringBuilder("!Type:Bank\n");
        for (String amount : amounts)
            text.append("D")
                    .append(date)
                    .append("\nPOperazione sintetica\nMNota sintetica\nT")
                    .append(amount)
                    .append("\n^\n");
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }
}
