package it.musina.imports;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MerchantSimilarityTest {
    @Test
    void isolatesExplicitMerchantFromChangingBankEnvelopeAndOldStoredKeys() {
        for (String value : new String[] {
            "PAGAMENTO DATA 01/02/2025 ORA 09:31 ESERCENTE PANI BUONI DEL 01/02/2025 ORE 09:31 N. CARTA 12345678",
            "OPERAZIONE DATA 02 02 25 ORA 15 42 CON CARTA DI ESERCENTE PANI BUONI DEL 02 02 25 ORE 15 42 N CARTA 87654321",
            "PAG.POS ESERCENTE: PANI BUONI DATA 03/02/2025 CARTA ****4321",
            "ESERCENTE PANI BUONI DEL 03 02 25 ORE 16 55 N"
        }) assertThat(MerchantResolver.key(value)).isEqualTo("PANI BUONI");
        assertThat(MerchantResolver.key("ESERCENTE FARMACIA DEL SOLE DEL 01/02/2025 N CARTA 12345678"))
                .isEqualTo("FARMACIA DEL SOLE");
        assertThat(MerchantResolver.key("ESERCENTE STUDIO CARTA E PENNA DEL 01/02/2025"))
                .isEqualTo("STUDIO CARTA E PENNA");
        assertThat(MerchantResolver.key("ESERCENTE EMPORIO 12 DEL 01/02/2025")).isEqualTo("EMPORIO 12");
    }

    @Test
    void recognizesSpellingAndLocationVariantsWithoutMergingDifferentNames() {
        assertThat(MerchantSimilarity.score("EMPORIOSINTETICO ALFA", "EMPORIOSINTETCO ALFA"))
                .isGreaterThanOrEqualTo(880);
        assertThat(MerchantSimilarity.score("EMPORIOSINTETICO ALFA", "EMPORIOSINTETICO ALFA MILANO"))
                .isGreaterThanOrEqualTo(880);
        assertThat(MerchantSimilarity.score("EMPORIOSINTETICO ALFA SRL", "EMPORIOSINTETICO ALFA S R L"))
                .isEqualTo(1000);
        assertThat(MerchantSimilarity.score("EMPORIOSINTETICO ALFA", "EMPORIOSINTETICO BETA"))
                .isLessThan(880);
        assertThat(MerchantSimilarity.score("BAR MARIO", "BAR MARIA")).isLessThan(880);
        assertThat(MerchantSimilarity.score("FARMACIA ALFA", "FARMACIA BETA")).isLessThan(880);
        assertThat(MerchantSimilarity.score("EMPORIOSINTETICO 12", "EMPORIOSINTETICO 13"))
                .isZero();
        assertThat(MerchantSimilarity.score("EMPORIOSINTETICO A1234567", "EMPORIOSINTETICO A1234568"))
                .isZero();
    }

    @Test
    void normalizesBankMetadataButKeepsMerchantIdentityAndShortNumbers() {
        String expected = "EMPORIOSINTETICO ALFA";
        for (String value : new String[] {
            "PAG.POS EMPORIOSINTETICO ALFA 03/02/2025 RIF 123456789",
            "PAG. POS Emporiosintético Alfa 2025-02-03 12:34 AUTH A123456",
            "PAGAMENTO CON CARTA EMPORIOSINTETICO ALFA CARD ****1234 3.2.25"
        }) {
            assertThat(MerchantResolver.key(value)).isEqualTo(expected);
            assertThat(MerchantResolver.key(MerchantResolver.key(value))).isEqualTo(expected);
        }
        assertThat(MerchantResolver.key("PAG.POS EMPORIOSINTETICO 12")).isEqualTo("EMPORIOSINTETICO 12");
        assertThat(MerchantResolver.key(null)).isNull();
        assertThat(MerchantResolver.key("PAG.POS")).isNull();
    }
}
