package it.musina.summaries;

import static it.musina.imports.BankOperationType.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BankOperationTypeTest {
    @Test
    void recognizesExplicitBankTypesAndUsesCauseBeforeDescription() {
        assertThat(recognize("Pagamento POS", "Dettaglio sintetico")).isEqualTo(POS);
        assertThat(recognize("Addebito diretto SEPA", "Dettaglio sintetico")).isEqualTo(SEPA);
        assertThat(recognize("SDD", "Dettaglio sintetico")).isEqualTo(SEPA);
        assertThat(recognize("PRELIEVO BANCOMAT", "Dettaglio sintetico")).isEqualTo(WITHDRAWAL);
        assertThat(recognize("BONIFICO SEPA", "Pagamento POS riportato in una nota"))
                .isEqualTo(TRANSFER);
        assertThat(recognize(null, "DISP.BONIF.SEPA BENEFICIARIO SINTETICO")).isEqualTo(TRANSFER);
        assertThat(recognize(null, "BONIF.SEPA BENEFICIARIO SINTETICO")).isEqualTo(TRANSFER);
        assertThat(recognize("Commissioni", "Dettaglio sintetico")).isEqualTo(FEES);
        assertThat(recognize(null, "  pagamento   p.o.s. esercente sintetico")).isEqualTo(POS);
        assertThat(recognize(null, "PAG.POS ESERCENTE SINTETICO")).isEqualTo(POS);
        assertThat(recognize(null, "PAG. POS ESERCENTE SINTETICO")).isEqualTo(POS);
        assertThat(recognize(null, "PAGAM. POS ESERCENTE SINTETICO")).isEqualTo(POS);
        assertThat(recognize(null, "ADDEBITO SDD utenza sintetica")).isEqualTo(SEPA);
        assertThat(recognize("Addebito diretto", "ADDEBITO DIRETTO ADDEBITO SDD CREDITORE SINTETICO"))
                .isEqualTo(SEPA);
        assertThat(recognize("Causale generica", "Prelevamento ATM sintetico")).isEqualTo(WITHDRAWAL);
        assertThat(recognize("Pagamento bancomat", "Descrizione sintetica")).isEqualTo(POS);
        assertThat(recognize("Addebito carta di credito", "Descrizione sintetica"))
                .isEqualTo(CARD);
        assertThat(recognize("Bonifico giroconto", "Descrizione sintetica")).isEqualTo(INTERNAL_TRANSFER);
        assertThat(recognize("Ricarica carta", "Descrizione sintetica")).isEqualTo(TOP_UP);
        assertThat(recognize("Imposta di bollo", "Descrizione sintetica")).isEqualTo(TAX);
        assertThat(recognize("Pagamento rata mutuo", "Descrizione sintetica")).isEqualTo(INSTALLMENT);
        assertThat(recognize("Commissioni pagamento POS", "Descrizione sintetica"))
                .isEqualTo(FEES);
    }

    @Test
    void keepsUnknownAmbiguousAndNarrativeMentionsUnclassified() {
        assertThat(recognize("POS e BONIFICO", "Pagamento POS")).isEqualTo(UNKNOWN);
        assertThat(recognize(null, "Nota sintetica: pagamento POS o bonifico da verificare"))
                .isEqualTo(UNKNOWN);
        assertThat(recognize(null, "POSIZIONE sintetica")).isEqualTo(UNKNOWN);
        assertThat(recognize("SEPA", "Operazione sintetica")).isEqualTo(UNKNOWN);
        assertThat(recognize("0000", "Operazione carta sintetica")).isEqualTo(UNKNOWN);
        assertThat(recognize(null, null)).isEqualTo(UNKNOWN);
    }
}
