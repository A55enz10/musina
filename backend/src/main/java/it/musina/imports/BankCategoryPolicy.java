package it.musina.imports;

import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** Causale come base; scelta merceologica solo per carte/POS e bonifici ordinari. */
public final class BankCategoryPolicy {
    public record Decision(boolean refinementRequired, String baseCategory) { }
    public record Classification(UUID categoryId, String name, String baseCategory, boolean automatic, boolean refinementRequired) { }
    private static final Pattern SALARY = Pattern.compile("\\b(?:STIPENDI[OIA]|EMOLUMENTI|SALARI[O]|PAGHE)\\b");
    private static final Pattern SALARY_PREFIX = Pattern.compile("^(?:(?:ACCREDITO|ACCREDITI|BONIFICO|PAGAMENTO)(?: DI| PER)?[ .:\\-]+){0,2}(?:STIPENDI[OIA]|EMOLUMENTI|SALARI[O]|PAGHE)\\b");
    private static final Pattern GIROCONTO_PREFIX = Pattern.compile("^(?:(?:BONIFICO|DISPOSIZIONE|DISP)(?: DI| PER)?[ .:\\-]+)?GIROCONT[OI]\\b");
    private BankCategoryPolicy() { }
    public static Classification classify(String cause, String description, BankOperationType manualType, boolean cardStatement,
            UUID category, String categoryName, boolean categoryAutomatic) {
        var decision = decide(cause, description, manualType, cardStatement);
        if (category != null && (!categoryAutomatic || decision.refinementRequired()))
            return new Classification(category, categoryName, null, categoryAutomatic, decision.refinementRequired());
        return new Classification(null, decision.baseCategory(), decision.baseCategory(), true, decision.refinementRequired());
    }
    public static Decision decide(String cause, String description, BankOperationType manualType, boolean cardStatement) {
        BankOperationType type = manualType != null ? manualType : BankOperationType.recognize(cause, description);
        if (type == BankOperationType.INTERNAL_TRANSFER || GIROCONTO_PREFIX.matcher(normalize(description)).find()) return new Decision(false, "Giroconti");
        if (type != BankOperationType.POS && type != BankOperationType.CARD
                && (SALARY.matcher(normalize(cause)).find() || SALARY_PREFIX.matcher(normalize(description)).find()))
            return new Decision(false, "Stipendi");
        if (type == BankOperationType.POS || type == BankOperationType.CARD || type == BankOperationType.TRANSFER
                || cardStatement && type == BankOperationType.UNKNOWN) return new Decision(true, null);
        if (type != BankOperationType.UNKNOWN) return new Decision(false, type.label());
        String label = cause == null ? "" : cause.strip().replaceAll("[\\s\\p{Z}]+", " ");
        return new Decision(false, label.isBlank() ? "Altre operazioni" : label.substring(0, Math.min(label.length(), 120)));
    }
    private static String normalize(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFKD).replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT).replaceAll("[\\s\\p{Z}]+", " ").strip();
    }
}
