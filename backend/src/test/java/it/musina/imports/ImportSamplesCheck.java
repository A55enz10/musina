package it.musina.imports;

import java.nio.file.*;
import java.util.EnumMap;
import java.util.List;

/** Esecuzione locale esplicita: stampa soltanto conteggi, mai righe, nomi file o eccezioni con dati. */
public class ImportSamplesCheck {
    public static void main(String[] args) throws Exception {
        int checked = 0, unsupported = 0;
        boolean operationTypes = "1".equals(System.getenv("MUSINA_SAMPLE_OPERATION_TYPES"));
        var totals = new EnumMap<BankOperationType, Long>(BankOperationType.class);
        try (var files = Files.list(Path.of(args[0]))) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                var parsers = path.toString().endsWith(".xlsx")
                        ? List.<BankFileImporter>of(new MpsAccountXlsxImporter(), new MpsQuickardXlsxImporter())
                        : path.toString().endsWith(".qif")
                                ? List.<BankFileImporter>of(new MpsQifImporter())
                                : List.<BankFileImporter>of();
                int matched = 0;
                for (var parser : parsers) {
                    try {
                        var rows = parser.analyze(Files.readAllBytes(path));
                        long errors = rows.stream()
                                .filter(r -> r.status() == ImportModels.RowStatus.ERROR)
                                .count();
                        long valid = rows.stream()
                                .filter(r -> r.status() == ImportModels.RowStatus.VALID)
                                .count();
                        if (errors != 0 || valid == 0)
                            throw new IllegalStateException("Campione con errori: " + errors);
                        System.out.println(parser.descriptor().id() + ": valide=" + valid + ", informative="
                                + (rows.size() - valid) + ", errori=" + errors);
                        if (operationTypes)
                            for (var row : rows) {
                                if (row.status() == ImportModels.RowStatus.VALID
                                        && ImportModels.exactAmount(row.amount())
                                                        .signum()
                                                < 0)
                                    totals.merge(
                                            BankOperationType.recognize(parser.cause(row), row.description()),
                                            1L,
                                            Long::sum);
                            }
                        matched++;
                    } catch (ImportFailure ex) {
                        System.out.println(parser.descriptor().id() + ": " + ex.getReason());
                    }
                }
                if (!parsers.isEmpty()) {
                    if (matched == 0 && operationTypes) {
                        unsupported++;
                        continue;
                    }
                    if (matched != 1) throw new IllegalStateException("Riconoscimento campione non univoco");
                    checked++;
                }
            }
        }
        if (checked == 0) throw new IllegalStateException("Nessun campione importabile presente");
        System.out.println("Campioni verificati in sola lettura: " + checked + "; nessuna persistenza bancaria.");
        if (operationTypes)
            totals.forEach((type, count) -> System.out.println("Tipo operazione " + type.name() + ": righe=" + count));
        if (operationTypes) System.out.println("File non supportati o non leggibili, lasciati intatti: " + unsupported);
    }
}
