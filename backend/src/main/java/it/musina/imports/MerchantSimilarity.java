package it.musina.imports;

import java.util.*;

/** Punteggio testuale 0..1000: non usa importi, date o dati di altre famiglie. */
final class MerchantSimilarity {
    private static final Set<String> NOISE = Set.of(
            "SRL",
            "SPA",
            "SNC",
            "SAS",
            "S",
            "R",
            "L",
            "P",
            "A",
            "DI",
            "DA",
            "DEL",
            "DELLA",
            "DEI",
            "IL",
            "LA",
            "E",
            "PRESSO",
            "PAG",
            "POS",
            "PAGAMENTO",
            "PAGAMENTI",
            "CARTA",
            "CARD",
            "BANCOMAT",
            "PAGOBANCOMAT",
            "ESERCENTE");
    private static final Set<String> GENERIC = Set.of(
            "BAR",
            "CAFFE",
            "CAFFETTERIA",
            "RISTORANTE",
            "RISTORANTI",
            "PIZZERIA",
            "FARMACIA",
            "SUPERMERCATO",
            "SUPERMERCATI",
            "NEGOZIO",
            "SHOP",
            "STORE",
            "MARKET",
            "SERVIZI",
            "PAGAMENTO");

    private MerchantSimilarity() {}

    private static List<String> tokens(String key) {
        return Arrays.stream(key.split(" "))
                .filter(token -> !NOISE.contains(token))
                .filter(token -> !token.matches("[0-9]{7,}"))
                .distinct()
                .toList();
    }

    static int score(String left, String right) {
        if (left == null || right == null) return 0;
        var a = tokens(left);
        var b = tokens(right);
        if (a.isEmpty() || b.isEmpty()) return 0;
        var digitsA = a.stream()
                .filter(token -> token.chars().anyMatch(Character::isDigit))
                .collect(java.util.stream.Collectors.toSet());
        var digitsB = b.stream()
                .filter(token -> token.chars().anyMatch(Character::isDigit))
                .collect(java.util.stream.Collectors.toSet());
        if (!digitsA.equals(digitsB)) return 0;
        var used = new HashSet<Integer>();
        int matched = 0;
        boolean distinctive = false;
        // Prima gli identici: una corrispondenza approssimata non può sottrarre un token esatto.
        for (var token : a) {
            int index = b.indexOf(token);
            if (index >= 0) {
                used.add(index);
                matched += token.length() * 1000;
                if (token.length() >= 5 && !GENERIC.contains(token)) distinctive = true;
            }
        }
        for (var token : a) {
            if (b.contains(token)) continue;
            int best = -1, bestDistance = Integer.MAX_VALUE;
            for (int i = 0; i < b.size(); i++) {
                String other = b.get(i);
                if (used.contains(i)
                        || GENERIC.contains(token)
                        || GENERIC.contains(other)
                        || Math.min(token.length(), other.length()) < 7) continue;
                int limit = Math.min(token.length(), other.length()) >= 12 ? 2 : 1;
                int distance = distance(token, other, limit);
                if (distance <= limit && distance < bestDistance) {
                    best = i;
                    bestDistance = distance;
                }
            }
            if (best >= 0) {
                used.add(best);
                matched += Math.min(token.length(), b.get(best).length()) * 920;
                distinctive = true;
            }
        }
        if (!distinctive) return 0;
        int length = Math.max(
                a.stream().mapToInt(String::length).sum(),
                b.stream().mapToInt(String::length).sum());
        int score = matched / length;
        // Un nome già conosciuto può avere una breve località/suffisso aggiuntivo.
        var shorter = a.size() <= b.size() ? a : b;
        var longer = a.size() <= b.size() ? b : a;
        if (shorter.stream().anyMatch(token -> token.length() >= 8 && !GENERIC.contains(token))
                && longer.size() - shorter.size() <= 2
                && longer.subList(0, shorter.size()).equals(shorter)) score = Math.max(score, 900);
        return score;
    }

    private static int distance(String a, String b, int limit) {
        if (Math.abs(a.length() - b.length()) > limit) return limit + 1;
        int[] previous = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previous[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int[] current = new int[b.length() + 1];
            current[0] = i;
            int minimum = i;
            for (int j = 1; j <= b.length(); j++) {
                current[j] = Math.min(
                        Math.min(current[j - 1] + 1, previous[j] + 1),
                        previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                minimum = Math.min(minimum, current[j]);
            }
            if (minimum > limit) return limit + 1;
            previous = current;
        }
        return previous[b.length()];
    }
}
