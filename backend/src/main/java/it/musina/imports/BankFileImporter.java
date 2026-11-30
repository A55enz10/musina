package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.util.List;

/** Un'implementazione per tracciato/versione; nessuna scrittura o classificazione nel parser. */
public interface BankFileImporter {
    ImporterView descriptor();

    List<ParsedRow> analyze(byte[] content);
    /** Causale distinta dalla descrizione, solo quando presente nel tracciato. */
    default String cause(ParsedRow row) {
        return null;
    }
    /** Valore fornito dal tracciato, senza interpretazioni del codice merceologico. */
    default String merchantCategory(ParsedRow row) {
        return null;
    }

    default boolean cardStatement() {
        return false;
    }
}
