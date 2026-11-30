package it.musina.imports;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MerchantKeywordsTest {
    @Test
    void matchesAllWholeWordsIgnoringOrderCaseAccentsAndBankAmounts() {
        String words = MerchantKeywords.normalize("negozio, ÀLFA negozio");
        assertThat(words).isEqualTo("ALFA NEGOZIO");
        assertThat(MerchantKeywords.matches("PAG.POS CANALE NEGOZIO ALFA IMP IN DIV ORIG 10 00 COM E 0 00", words))
                .isTrue();
        assertThat(MerchantKeywords.matches("ALFA NEGOZIO IMP IN DIV ORIG 89 70 COM E 1 20", words))
                .isTrue();
        assertThat(MerchantKeywords.matches("NEGOZIO ALFABETICO", words)).isFalse();
        assertThat(MerchantKeywords.matches("NEGOZIO BETA", words)).isFalse();
        assertThat(MerchantKeywords.normalize(" ")).isNull();
    }

    @Test
    void rejectsEmptyPatternsAndExcessiveInputWithoutRegexOrSqlSemantics() {
        assertThatThrownBy(() -> MerchantKeywords.normalize(".*%")).isInstanceOf(ImportFailure.class);
        assertThatThrownBy(() -> MerchantKeywords.normalize("x".repeat(161))).isInstanceOf(ImportFailure.class);
        assertThatThrownBy(() -> MerchantKeywords.normalize("a b c d e f g h i j k l m"))
                .isInstanceOf(ImportFailure.class);
        assertThat(MerchantKeywords.matches("NEGOZIO ALFA", MerchantKeywords.normalize("ALFA OR 1 1")))
                .isFalse();
    }
}
