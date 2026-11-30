package it.musina.accounts;

import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;

public final class AccountModels {
    private AccountModels() {}

    public enum OwnershipType {
        PERSONAL,
        JOINT
    }

    public record PersonView(UUID id, String name, boolean archived) {}

    public record AccountView(
            UUID id,
            String name,
            OwnershipType ownershipType,
            List<UUID> ownerIds,
            String currency,
            boolean archived) {}

    public record GroupView(
            UUID id,
            String name,
            boolean archived,
            List<UUID> personIds,
            List<UUID> accountIds,
            List<AccountView> effectiveAccounts) {}

    public record PersonInput(
            @NotBlank @Size(max = 100) String name, @NotNull Boolean archived) {}

    public record AccountInput(
            @NotBlank @Size(max = 100) String name,
            @NotNull OwnershipType ownershipType,
            @NotNull @Size(min = 1, max = 1000) List<@NotNull UUID> ownerIds,
            @NotNull Boolean archived) {}

    public record GroupInput(
            @NotBlank @Size(max = 100) String name,
            @NotNull @Size(max = 1000) List<@NotNull UUID> personIds,
            @NotNull @Size(max = 1000) List<@NotNull UUID> accountIds,
            @NotNull Boolean archived) {}

    public record PreviewInput(
            @NotNull @Size(max = 1000) List<@NotNull UUID> personIds,
            @NotNull @Size(max = 1000) List<@NotNull UUID> accountIds) {}
}
