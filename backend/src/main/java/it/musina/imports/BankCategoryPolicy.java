package it.musina.imports;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Causale come base: POS/carte e bonifici ordinari richiedono una scelta merceologica, gli altri movimenti ricevono
 * la categoria di sistema del tipo riconosciuto.
 */
public final class BankCategoryPolicy {
    /** Versione delle regole salvata sui movimenti; incrementarla quando cambia l'esito della decisione. */
    public static final int VERSION = 1;

    /** Categorie di base presenti nel dizionario di ogni famiglia (V12), collegate tramite {@code system_key}. */
    public enum SystemCategory {
        SEPA("Addebiti SEPA"),
        WITHDRAWAL("Prelievi"),
        FEES("Commissioni e spese bancarie"),
        INTERNAL_TRANSFER("Giroconti"),
        TOP_UP("Ricariche"),
        TAX("Imposte e tributi"),
        INSTALLMENT("Rate e finanziamenti"),
        SALARY("Stipendi"),
        OTHER("Altre operazioni"),
        /** Selezionabili per il report (ADR 0023), mai assegnate dal riconoscimento automatico. */
        INVESTMENT("Investimenti / Versamenti PAC"),
        OTHER_INCOME("Altre entrate");

        private final String label;

        SystemCategory(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * Esito del riconoscimento: tipo bancario automatico, obbligo di scelta e categoria di sistema (nulla quando serve
     * la scelta).
     */
    public record Decision(
            BankOperationType automaticType, boolean refinementRequired, SystemCategory systemCategory) {}

    private static final Pattern SALARY = Pattern.compile("\\b(?:STIPENDI[OIA]|EMOLUMENTI|SALARI[O]|PAGHE)\\b");
    private static final Pattern SALARY_PREFIX = Pattern.compile(
            "^(?:(?:ACCREDITO|ACCREDITI|BONIFICO|PAGAMENTO)(?: DI| PER)?[ .:\\-]+){0,2}(?:STIPENDI[OIA]|EMOLUMENTI|SALARI[O]|PAGHE)\\b");
    private static final Pattern GIROCONTO_PREFIX =
            Pattern.compile("^(?:(?:BONIFICO|DISPOSIZIONE|DISP)(?: DI| PER)?[ .:\\-]+)?GIROCONT[OI]\\b");

    private BankCategoryPolicy() {}

    public static Decision decide(
            String cause, String description, BankOperationType manualType, boolean cardStatement) {
        BankOperationType automatic = BankOperationType.recognize(cause, description);
        BankOperationType type = manualType != null ? manualType : automatic;
        if (type == BankOperationType.INTERNAL_TRANSFER
                || GIROCONTO_PREFIX.matcher(normalize(description)).find())
            return new Decision(automatic, false, SystemCategory.INTERNAL_TRANSFER);
        if (type != BankOperationType.POS
                && type != BankOperationType.CARD
                && (SALARY.matcher(normalize(cause)).find()
                        || SALARY_PREFIX.matcher(normalize(description)).find()))
            return new Decision(automatic, false, SystemCategory.SALARY);
        if (type == BankOperationType.POS
                || type == BankOperationType.CARD
                || type == BankOperationType.TRANSFER
                || cardStatement && type == BankOperationType.UNKNOWN) return new Decision(automatic, true, null);
        return new Decision(
                automatic,
                false,
                switch (type) {
                    case SEPA -> SystemCategory.SEPA;
                    case WITHDRAWAL -> SystemCategory.WITHDRAWAL;
                    case FEES -> SystemCategory.FEES;
                    case TOP_UP -> SystemCategory.TOP_UP;
                    case TAX -> SystemCategory.TAX;
                    case INSTALLMENT -> SystemCategory.INSTALLMENT;
                    default -> SystemCategory.OTHER;
                });
    }

    private static String normalize(String value) {
        return value == null
                ? ""
                : Normalizer.normalize(value, Normalizer.Form.NFKD)
                        .replaceAll("\\p{M}", "")
                        .toUpperCase(Locale.ROOT)
                        .replaceAll("[\\s\\p{Z}]+", " ")
                        .strip();
    }
}
