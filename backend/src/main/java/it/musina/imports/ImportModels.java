package it.musina.imports;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ImportModels {
    private ImportModels() {}

    public enum DateKind {
        BOOKING,
        VALUE,
        OPERATION
    }

    public enum RowStatus {
        VALID,
        INFO,
        ERROR
    }

    public enum MovementDirection {
        ALL,
        INCOMING,
        OUTGOING
    }

    public enum OperationTypeSource {
        AUTOMATIC,
        MANUAL
    }

    /** {@code systemKey} valorizzata per le categorie di base del riconoscimento: non rimovibili. */
    public record MerchantCategory(
            UUID id,
            String name,
            String macrocategory,
            String subcategory,
            UUID parentId,
            boolean archived,
            String systemKey,
            CategoryNature nature) {}

    public record CategoryNatureInput(@NotNull CategoryNature nature) {}

    public record MerchantCategoryInput(
            @NotBlank @Size(max = 80) String name, UUID parentId) {}

    /** Con {@code keywords} la scelta diventa anche una regola della famiglia, applicata subito alle voci non manuali. */
    public record MerchantCategoryAssignment(
            @NotNull @Min(0) Integer version,
            UUID categoryId,
            boolean rememberMerchant,
            @Size(max = 160) String keywords) {
        public MerchantCategoryAssignment(Integer version, UUID categoryId) {
            this(version, categoryId, false, null);
        }

        public MerchantCategoryAssignment(Integer version, UUID categoryId, boolean rememberMerchant) {
            this(version, categoryId, rememberMerchant, null);
        }
    }

    public record KeywordRule(String keywords, UUID categoryId, String categoryName, OffsetDateTime updatedAt) {}

    public record KeywordRuleInput(
            @NotBlank @Size(max = 160) String keywords,
            @NotNull UUID categoryId) {}

    public record SimilarOccurrences(int count) {}

    public record BulkCategoryAssignment(
            @NotNull @Min(0) Integer version,
            @NotNull UUID categoryId,
            @NotNull @Min(1) Integer expectedCount,
            @Size(max = 160) String keywords) {
        public BulkCategoryAssignment(Integer version, UUID categoryId, Integer expectedCount) {
            this(version, categoryId, expectedCount, null);
        }
    }

    public record RowCategory(
            int position,
            ParsedRow row,
            String merchant,
            UUID categoryId,
            String categoryName,
            int version,
            boolean automatic,
            boolean refinementRequired) {}

    public record OperationTypeInput(
            @NotNull @Min(0) Integer version,
            BankOperationType operationType,
            @NotNull Boolean automatic) {
        @AssertTrue(message = "Scegli un tipo oppure il riconoscimento automatico")
        public boolean isChoiceValid() {
            return automatic != null && (automatic ? operationType == null : operationType != null);
        }
    }

    public record AccountActivityItem(
            UUID id,
            LocalDate date,
            DateKind dateKind,
            String amount,
            String currency,
            String cause,
            String description,
            BankOperationType operationType,
            OperationTypeSource operationTypeSource,
            int operationTypeVersion,
            BankOperationType manualOperationType,
            UUID merchantCategoryId,
            String merchantCategoryName,
            int merchantCategoryVersion,
            String sourceMerchantCategory,
            String merchant,
            boolean categoryAutomatic,
            boolean refinementRequired) {}

    public record AccountActivityPage(List<AccountActivityItem> items, long total, int page, int size) {}

    public record ImporterView(String id, String name, String version, String extension, List<DateKind> dateKinds) {}

    public record ParsedRow(
            int position,
            String location,
            RowStatus status,
            LocalDate bookingDate,
            LocalDate valueDate,
            LocalDate operationDate,
            String description,
            String amount,
            String message,
            Map<String, String> source) {
        public ParsedRow {
            source = Map.copyOf(source);
        }

        public List<LocalDate> dates() {
            return java.util.stream.Stream.of(bookingDate, valueDate, operationDate)
                    .filter(java.util.Objects::nonNull)
                    .toList();
        }
    }

    public record BatchView(
            UUID id,
            UUID accountId,
            String importerId,
            String status,
            int version,
            OffsetDateTime createdAt,
            int validRows,
            int infoRows,
            int errorRows,
            List<ParsedRow> rows) {}

    public record ConfirmInput(@Min(1) int version, @NotNull Boolean accountConfirmed, boolean categoriesRequired) {
        public ConfirmInput(int version, Boolean accountConfirmed) {
            this(version, accountConfirmed, false);
        }
    }

    public record MovementView(
            UUID id,
            LocalDate bookingDate,
            LocalDate valueDate,
            LocalDate operationDate,
            String description,
            String amount,
            String currency,
            String classification,
            UUID importId) {}

    public record MovementPage(List<MovementView> items, long total, long missingDate, int page, int size) {}

    public record Original(byte[] bytes, String extension) {}

    public static BigDecimal exactAmount(String raw) {
        if (raw == null || raw.length() > 64) throw new IllegalArgumentException();
        BigDecimal value = new BigDecimal(raw);
        if (value.precision() > 32 || value.scale() > 32 || (long) value.precision() - value.scale() > 17)
            throw new IllegalArgumentException();
        value = value.setScale(2, java.math.RoundingMode.UNNECESSARY);
        if (value.precision() > 19) throw new IllegalArgumentException();
        return value;
    }
}
