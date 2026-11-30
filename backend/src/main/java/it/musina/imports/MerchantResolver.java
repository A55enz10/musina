package it.musina.imports;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class MerchantResolver {
    private static final Pattern MERCHANT = Pattern.compile("\\bESERCENTE\\b[\\s:=\\-]*(.+)", Pattern.DOTALL);
    private static final Pattern METADATA = Pattern.compile(
            "\\s+(?:(?:DEL|DATA|ORA|ORE)\\b(?=\\s*[:=]?\\s*\\d)|(?:N[. ]*(?:CARTA|CARD)|CARTA|CARD|PAN)\\b(?=\\s*[:.=-]?\\s*(?:N[. ]*)?[0-9*X])|(?:RIFERIMENTO|RIF|REF|AUTH|AUTORIZZAZIONE|TERMINALE|TERM)\\b(?=\\s*[:.=-]?\\s*[A-Z0-9*\\-]*[0-9*]))");
    private final JdbcClient jdbc;

    public MerchantResolver(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public static String key(String description) {
        if (description == null) return null;
        String text = Normalizer.normalize(description, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT);
        var merchant = MERCHANT.matcher(text);
        if (merchant.find()) {
            text = merchant.group(1).strip();
            var metadata = METADATA.matcher(text);
            if (metadata.find()) text = text.substring(0, metadata.start());
        }
        String key = text.replaceAll(
                        "\\b(?:\\d{1,2}[/.\\-]\\d{1,2}[/.\\-](?:\\d{4}|\\d{2})|\\d{4}-\\d{2}-\\d{2})\\b", " ")
                .replaceAll("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b", " ")
                .replaceAll(
                        "\\b(?:CARTA|CARD|PAN|AUTORIZZAZIONE|AUTH|RIFERIMENTO|RIF|REF|TERMINALE|TERM)\\s*[:.#=\\-]?\\s*(?=[A-Z0-9*\\-]*[0-9*])[A-Z0-9*\\-]{3,}",
                        " ")
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .strip()
                .replaceAll(" +", " ")
                .replaceFirst(
                        "^(?:(?:PAGAMENTO|PAGAMENTI|PAG|ADDEBITO|OPERAZIONE) ?)?(?:POS|PAGOBANCOMAT)(?: |$)|^(?:PAGAMENTO CON CARTA|PAGAMENTO CARTA|ADDEBITO CARTA)(?: |$)",
                        "")
                .strip();
        return key.isBlank() || key.length() > 512 ? null : key;
    }

    public UUID resolve(UUID family, String key) {
        return forFamily(family).resolve(key);
    }

    private record Rule(String original, String normalized, UUID category) {}

    private record Hint(String token, UUID category) {}

    private record KeywordRule(String words, UUID category) {}

    public Session forFamily(UUID family) {
        var rules = jdbc.sql("""
                SELECT r.merchant_key,r.category_id FROM merchant_category_rules r JOIN merchant_categories c
                ON c.family_id=r.family_id AND c.id=r.category_id
                WHERE r.family_id=:f AND NOT c.archived ORDER BY r.merchant_key
                """)
                .param("f", family)
                .query((rs, row) -> new Rule(
                        rs.getString("merchant_key"),
                        key(rs.getString("merchant_key")),
                        rs.getObject("category_id", UUID.class)))
                .list();
        var hints = jdbc.sql("""
                SELECT h.token,c.id FROM merchant_category_hints h JOIN merchant_categories c ON c.catalog_order=h.catalog_order
                WHERE c.family_id=:f AND NOT c.archived
                """)
                .param("f", family)
                .query((rs, row) -> new Hint(rs.getString("token"), rs.getObject("id", UUID.class)))
                .list();
        var keywords = jdbc.sql("""
                SELECT r.keywords,r.category_id FROM merchant_keyword_rules r JOIN merchant_categories c
                ON c.family_id=r.family_id AND c.id=r.category_id WHERE r.family_id=:f AND NOT c.archived
                ORDER BY r.keywords
                """)
                .param("f", family)
                .query((rs, row) -> new KeywordRule(rs.getString("keywords"), rs.getObject("category_id", UUID.class)))
                .list();
        var system = new EnumMap<BankCategoryPolicy.SystemCategory, UUID>(BankCategoryPolicy.SystemCategory.class);
        jdbc.sql("SELECT system_key,id FROM merchant_categories WHERE family_id=:f AND system_key IS NOT NULL")
                .param("f", family)
                .query((rs, row) -> Map.entry(
                        BankCategoryPolicy.SystemCategory.valueOf(rs.getString("system_key")),
                        rs.getObject("id", UUID.class)))
                .list()
                .forEach(entry -> system.put(entry.getKey(), entry.getValue()));
        return new Session(rules, hints, keywords, system);
    }

    public static final class Session {
        private final List<Rule> rules;
        private final List<Hint> hints;
        private final List<KeywordRule> keywords;
        private final Map<BankCategoryPolicy.SystemCategory, UUID> system;

        private Session(
                List<Rule> rules,
                List<Hint> hints,
                List<KeywordRule> keywords,
                Map<BankCategoryPolicy.SystemCategory, UUID> system) {
            this.rules = rules;
            this.hints = hints;
            this.keywords = keywords;
            this.system = system;
        }

        /**
         * Precedenza automatica: parole chiave su qualunque tipo bancario, poi associazioni esercente per i movimenti
         * da specializzare, altrimenti categoria di sistema. Parole chiave ambigue lasciano la scelta all'utente sui
         * movimenti da specializzare e la categoria di sistema sugli altri.
         */
        public UUID categorize(BankCategoryPolicy.Decision decision, String description) {
            var keyword = keywordMatch(description);
            if (keyword.matched() && keyword.category() != null) return keyword.category();
            if (decision.refinementRequired()) return keyword.matched() ? null : merchant(key(description));
            return system.get(decision.systemCategory());
        }

        public UUID system(BankCategoryPolicy.SystemCategory category) {
            return system.get(category);
        }

        public UUID resolve(String input) {
            return resolve(input, input);
        }

        public UUID resolve(String input, String originalDescription) {
            var keyword = keywordMatch(originalDescription);
            return keyword.matched() ? keyword.category() : merchant(input);
        }

        private record KeywordMatch(boolean matched, UUID category) {}

        private KeywordMatch keywordMatch(String description) {
            var matching = keywords.stream()
                    .filter(rule -> MerchantKeywords.matches(description, rule.words()))
                    .toList();
            if (matching.isEmpty()) return new KeywordMatch(false, null);
            int specificity = matching.stream()
                    .mapToInt(rule -> MerchantKeywords.specificity(rule.words()))
                    .max()
                    .orElseThrow();
            var categories = matching.stream()
                    .filter(rule -> MerchantKeywords.specificity(rule.words()) == specificity)
                    .map(KeywordRule::category)
                    .distinct()
                    .toList();
            return new KeywordMatch(true, categories.size() == 1 ? categories.getFirst() : null);
        }

        private UUID merchant(String input) {
            String normalized = key(input);
            if (normalized == null) return null;
            var exact = rules.stream()
                    .filter(rule -> rule.original().equals(normalized))
                    .findFirst();
            if (exact.isPresent()) return exact.get().category();
            var scores = new HashMap<UUID, Integer>();
            for (var rule : rules)
                scores.merge(
                        rule.category(),
                        normalized.equals(rule.normalized())
                                ? 1000
                                : MerchantSimilarity.score(normalized, rule.normalized()),
                        Math::max);
            var best = scores.entrySet().stream()
                    .filter(entry -> entry.getValue() >= 880)
                    .sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed())
                    .toList();
            if (best.size() > 1 && best.getFirst().getValue() - best.get(1).getValue() < 80) return null;
            var tokens = Set.copyOf(List.of(normalized.split(" ")));
            var hinted = hints.stream()
                    .filter(hint -> tokens.contains(hint.token()))
                    .map(Hint::category)
                    .distinct()
                    .toList();
            if (!best.isEmpty()) {
                UUID candidate = best.getFirst().getKey();
                if (hinted.stream().anyMatch(category -> !category.equals(candidate))) return null;
                return candidate;
            }
            return hinted.size() == 1 ? hinted.getFirst() : null;
        }
    }

    public void remember(UUID family, UUID actor, String key, UUID category) {
        key = key(key);
        if (key == null || category == null) return;
        jdbc.sql("""
                INSERT INTO merchant_category_rules(family_id,merchant_key,category_id,updated_by) VALUES (:f,:key,:c,:u)
                ON CONFLICT(family_id,merchant_key) DO UPDATE SET category_id=EXCLUDED.category_id,
                    updated_by=EXCLUDED.updated_by,updated_at=CURRENT_TIMESTAMP
                """)
                .param("f", family)
                .param("key", key)
                .param("c", category)
                .param("u", actor)
                .update();
    }

    public void rememberKeywords(UUID family, UUID actor, String keywords, UUID category) {
        String normalized = MerchantKeywords.normalize(keywords);
        if (normalized == null) return;
        jdbc.sql("""
                INSERT INTO merchant_keyword_rules(family_id,keywords,category_id,updated_by) VALUES (:f,:words,:c,:u)
                ON CONFLICT(family_id,keywords) DO UPDATE SET category_id=EXCLUDED.category_id,updated_by=EXCLUDED.updated_by,updated_at=CURRENT_TIMESTAMP
                """)
                .param("f", family)
                .param("words", normalized)
                .param("c", category)
                .param("u", actor)
                .update();
    }

    /** Stesso esercente o nome simile oltre la soglia conservativa (880/1000). */
    public static boolean similar(String first, String second) {
        first = key(first);
        second = key(second);
        return first != null
                && second != null
                && (first.equals(second) || MerchantSimilarity.score(first, second) >= 880);
    }
}
