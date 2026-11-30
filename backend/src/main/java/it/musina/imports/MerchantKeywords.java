package it.musina.imports;

import java.text.Normalizer;
import java.util.*;

/** Parole letterali, tutte presenti e intere: nessuna regex o ricerca approssimata. */
public final class MerchantKeywords {
    private MerchantKeywords() {}

    private static Set<String> words(String text) {
        if (text == null) return Set.of();
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .strip();
        return normalized.isBlank() ? Set.of() : new TreeSet<>(List.of(normalized.split(" +")));
    }

    public static String normalize(String input) {
        if (input == null || input.isBlank()) return null;
        if (input.length() > 160) throw new ImportFailure("Parole chiave oltre 160 caratteri");
        var words = words(input);
        if (words.isEmpty() || words.size() > 12) throw new ImportFailure("Inserisci da 1 a 12 parole chiave");
        String normalized = String.join(" ", words);
        if (normalized.length() > 160) throw new ImportFailure("Parole chiave oltre 160 caratteri");
        return normalized;
    }

    public static boolean matches(String description, String normalized) {
        return normalized != null && words(description).containsAll(List.of(normalized.split(" ")));
    }

    public static int specificity(String normalized) {
        return normalized.split(" ").length;
    }
}
