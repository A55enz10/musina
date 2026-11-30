package it.musina.imports;

import static it.musina.imports.ImportModels.*;
import static org.assertj.core.api.Assertions.*;

import java.io.*;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class BankFileImporterTest {
    private final BankFileImporter account = new MpsAccountXlsxImporter();
    private final BankFileImporter quickard = new MpsQuickardXlsxImporter();
    private final BankFileImporter qif = new MpsQifImporter();

    @Test
    void sharedContractKeepsDifferentMpsLayoutsSeparate() {
        var registry = new ImporterRegistry(List.of(account, quickard, qif));
        assertThat(registry.descriptors()).hasSize(3);
        assertThat(registry.descriptors().stream().map(ImporterView::id)).doesNotHaveDuplicates();
        assertThatThrownBy(() -> registry.require("unknown")).isInstanceOf(ImportFailure.class);
        assertThatThrownBy(() -> new ImporterRegistry(List.of(account, account)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> quickard.analyze(SyntheticStatements.xlsx(true, LocalDate.of(2025, 2, 3), "-1.00")))
                .isInstanceOf(ImportFailure.class);
    }

    @Test
    void accountingPreservesDatesExactSignedAmountsAndDuplicateOccurrences() {
        var rows = account.analyze(
                SyntheticStatements.xlsx(true, LocalDate.of(2025, 2, 3), "-10.30", "-10.30", "2000.01"));
        assertThat(rows).hasSize(4);
        assertThat(rows.get(0).bookingDate()).isEqualTo(LocalDate.of(2025, 2, 3));
        assertThat(rows.get(0).valueDate()).isEqualTo(LocalDate.of(2025, 2, 2));
        assertThat(rows.get(0).operationDate()).isNull();
        assertThat(rows.stream().filter(r -> r.status() == RowStatus.VALID).map(ParsedRow::amount))
                .containsExactly("-10.30", "-10.30", "2000.01");
        assertThat(rows.stream().map(ParsedRow::position)).doesNotHaveDuplicates();
        assertThat(rows.getLast().status()).isEqualTo(RowStatus.INFO);
        assertThat(rows.getFirst().source()).containsKey("G20");
    }

    @Test
    void quickardUsesOnlyItsActualOperationDateAndPreservesRawMerchantCategory() {
        var row = quickard.analyze(SyntheticStatements.xlsx(false, LocalDate.of(2025, 1, 31), "-7.99"))
                .getFirst();
        assertThat(row.status()).isEqualTo(RowStatus.VALID);
        assertThat(row.operationDate()).isEqualTo(LocalDate.of(2025, 1, 31));
        assertThat(row.bookingDate()).isNull();
        assertThat(row.valueDate()).isNull();
        assertThat(row.source()).containsKey("D16");
        assertThat(quickard.merchantCategory(row)).isEqualTo("0000");
        assertThat(account.merchantCategory(row)).isNull();
    }

    @Test
    void excessiveScaleIsAnErrorNotAnAutomaticRounding() {
        var rows = account.analyze(SyntheticStatements.xlsx(true, LocalDate.of(2025, 2, 3), "-10.001", "8.00"));
        assertThat(rows.getFirst().status()).isEqualTo(RowStatus.ERROR);
        assertThat(rows.get(1).status()).isEqualTo(RowStatus.VALID);
        assertThat(rows.getFirst().message()).doesNotContain("10.001");
    }

    @Test
    void hugeExponentsAndAmountsCannotCauseUnboundedDecimalExpansion() {
        assertThatThrownBy(() -> exactAmount("1E+1000000000")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> exactAmount("0.000000000000000000000000000000001"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> exactAmount("100000000000000000.00")).isInstanceOf(IllegalArgumentException.class);
        assertThat(exactAmount("99999999999999999.99").toPlainString()).isEqualTo("99999999999999999.99");
    }

    @Test
    void qifItalianDialectIsDeterministicUnderAnotherSystemLocale() {
        Locale old = Locale.getDefault();
        try {
            Locale.setDefault(Locale.US);
            var rows = qif.analyze(SyntheticStatements.qif("03/02/2025", "-1.234,56", "10,00", "10,00"));
            assertThat(rows.stream().map(ParsedRow::amount)).containsExactly("-1234.56", "10.00", "10.00");
            assertThat(rows.getFirst().operationDate()).isEqualTo(LocalDate.of(2025, 2, 3));
        } finally {
            Locale.setDefault(old);
        }
    }

    @Test
    void qifInvalidDateOtherDialectAndUnterminatedRecordsStayErrors() {
        assertThat(qif.analyze(SyntheticStatements.qif("31/02/2025", "1,00"))
                        .getFirst()
                        .status())
                .isEqualTo(RowStatus.ERROR);
        assertThat(qif.analyze(SyntheticStatements.qif("03/02/2025", "1.00"))
                        .getFirst()
                        .status())
                .isEqualTo(RowStatus.ERROR);
        assertThat(qif.analyze("!Type:Bank\nD03/02/2025\nT1,00\nPx".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .getFirst()
                        .status())
                .isEqualTo(RowStatus.ERROR);
        assertThatThrownBy(() -> qif.analyze("!Type:Cash\n".getBytes())).isInstanceOf(ImportFailure.class);
    }

    @Test
    void formulaIsRejectedWithoutEvaluationOrLeakingItsContents() throws Exception {
        byte[] input = SyntheticStatements.xlsx(true, LocalDate.of(2025, 2, 3), "1.00");
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(input));
                var out = new ByteArrayOutputStream()) {
            book.getSheetAt(0).getRow(19).getCell(6).setCellFormula("1+2");
            book.write(out);
            assertThatThrownBy(() -> account.analyze(out.toByteArray()))
                    .isInstanceOf(ImportFailure.class)
                    .hasMessageNotContaining("1+2");
        }
    }

    @Test
    void oversizedAndExpandedZipFilesAreRejected() throws Exception {
        assertThatThrownBy(() -> account.analyze(new byte[5 * 1024 * 1024 + 1])).isInstanceOf(ImportFailure.class);
        try (var out = new ByteArrayOutputStream();
                var zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("xl/workbook.xml"));
            zip.write(new byte[10 * 1024 * 1024 + 1]);
            zip.closeEntry();
            zip.finish();
            assertThatThrownBy(() -> account.analyze(out.toByteArray())).isInstanceOf(ImportFailure.class);
        }
    }
}
