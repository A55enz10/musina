package it.musina.imports;

import static org.assertj.core.api.Assertions.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BankCategoryPolicyTest {
    @Test void usesBankCausesExceptForPosCardsAndOrdinaryTransfers() {
        assertThat(BankCategoryPolicy.decide("GIROCONTO", "Destinazione sintetica", null, false)).isEqualTo(new BankCategoryPolicy.Decision(false, "Giroconti"));
        assertThat(BankCategoryPolicy.decide(null, "BONIFICO PER GIROCONTO sintetico", null, false).refinementRequired()).isFalse();
        assertThat(BankCategoryPolicy.decide("BONIFICO", "ACCREDITO STIPENDIO sintetico", null, false)).isEqualTo(new BankCategoryPolicy.Decision(false, "Stipendi"));
        assertThat(BankCategoryPolicy.decide(null, "BONIFICO ACCREDITO EMOLUMENTI sintetico", null, false).baseCategory()).isEqualTo("Stipendi");
        assertThat(BankCategoryPolicy.decide("BONIFICO", "Beneficiario sintetico", null, false).refinementRequired()).isTrue();
        assertThat(BankCategoryPolicy.decide("PAGAMENTO POS", "Esercente sintetico", null, false).refinementRequired()).isTrue();
        assertThat(BankCategoryPolicy.decide(null, "Esercente sintetico", null, true).refinementRequired()).isTrue();
        assertThat(BankCategoryPolicy.decide("ADDEBITO SEPA", "Creditore sintetico", null, false).baseCategory()).isEqualTo("Addebiti SEPA");
        assertThat(BankCategoryPolicy.decide("Causale specifica sintetica", "Dettaglio sintetico", null, false).baseCategory()).isEqualTo("Causale specifica sintetica");
        assertThat(BankCategoryPolicy.decide(null, "Voce sintetica", null, false)).isEqualTo(new BankCategoryPolicy.Decision(false, "Altre operazioni"));
    }
    @Test void keepsExplicitChoicesAndUsesCauseInsteadOfOldAutomaticMerchantAssignments() {
        UUID id = UUID.randomUUID();
        var explicit = BankCategoryPolicy.classify("GIROCONTO", "Sintetico", null, false, id, "Casa", false);
        assertThat(explicit.categoryId()).isEqualTo(id); assertThat(explicit.name()).isEqualTo("Casa");
        var automatic = BankCategoryPolicy.classify("GIROCONTO", "Sintetico", null, false, id, "Casa", true);
        assertThat(automatic.categoryId()).isNull(); assertThat(automatic.baseCategory()).isEqualTo("Giroconti");
    }
}
