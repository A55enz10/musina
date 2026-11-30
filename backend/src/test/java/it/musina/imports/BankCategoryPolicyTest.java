package it.musina.imports;

import static org.assertj.core.api.Assertions.*;

import it.musina.imports.BankCategoryPolicy.SystemCategory;
import org.junit.jupiter.api.Test;

class BankCategoryPolicyTest {
    @Test
    void usesBankCausesExceptForPosCardsAndOrdinaryTransfers() {
        assertThat(BankCategoryPolicy.decide("GIROCONTO", "Destinazione sintetica", null, false))
                .isEqualTo(new BankCategoryPolicy.Decision(
                        BankOperationType.INTERNAL_TRANSFER, false, SystemCategory.INTERNAL_TRANSFER));
        assertThat(BankCategoryPolicy.decide(null, "BONIFICO PER GIROCONTO sintetico", null, false)
                        .systemCategory())
                .isEqualTo(SystemCategory.INTERNAL_TRANSFER);
        assertThat(BankCategoryPolicy.decide("BONIFICO", "ACCREDITO STIPENDIO sintetico", null, false))
                .isEqualTo(new BankCategoryPolicy.Decision(BankOperationType.TRANSFER, false, SystemCategory.SALARY));
        assertThat(BankCategoryPolicy.decide(null, "BONIFICO ACCREDITO EMOLUMENTI sintetico", null, false)
                        .systemCategory())
                .isEqualTo(SystemCategory.SALARY);
        assertThat(BankCategoryPolicy.decide("BONIFICO", "Beneficiario sintetico", null, false))
                .isEqualTo(new BankCategoryPolicy.Decision(BankOperationType.TRANSFER, true, null));
        assertThat(BankCategoryPolicy.decide("PAGAMENTO POS", "Esercente sintetico", null, false)
                        .refinementRequired())
                .isTrue();
        assertThat(BankCategoryPolicy.decide(null, "Esercente sintetico", null, true)
                        .refinementRequired())
                .isTrue();
        assertThat(BankCategoryPolicy.decide("ADDEBITO SEPA", "Creditore sintetico", null, false)
                        .systemCategory())
                .isEqualTo(SystemCategory.SEPA);
        assertThat(BankCategoryPolicy.decide("PAGAMENTO F24", "Delega sintetica", null, false)
                        .systemCategory())
                .isEqualTo(SystemCategory.TAX);
        // Le causali non riconosciute confluiscono in una sola categoria, senza crearne di nuove.
        assertThat(BankCategoryPolicy.decide("Causale specifica sintetica", "Dettaglio sintetico", null, false))
                .isEqualTo(new BankCategoryPolicy.Decision(BankOperationType.UNKNOWN, false, SystemCategory.OTHER));
        assertThat(BankCategoryPolicy.decide(null, "Voce sintetica", null, false)
                        .systemCategory())
                .isEqualTo(SystemCategory.OTHER);
    }

    @Test
    void manualTypeDrivesTheDecisionButKeepsTheAutomaticType() {
        var decision = BankCategoryPolicy.decide("PAGAMENTO POS", "Esercente sintetico", BankOperationType.TAX, false);
        assertThat(decision.automaticType()).isEqualTo(BankOperationType.POS);
        assertThat(decision.refinementRequired()).isFalse();
        assertThat(decision.systemCategory()).isEqualTo(SystemCategory.TAX);
    }
}
