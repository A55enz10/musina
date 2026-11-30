package it.musina.accounts;

import static it.musina.accounts.AccountModels.*;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Unica risoluzione del perimetro, riutilizzabile dai futuri report. Nessuna cache derivata. */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class GroupAccountResolver {
    private final AccountRepository repository;

    public GroupAccountResolver(AccountRepository repository) {
        this.repository = repository;
    }

    public List<AccountView> resolve(UUID family, UUID group) {
        repository.require(AccountRepository.Entity.GROUP, family, group);
        return preview(
                family,
                repository.links(AccountRepository.Link.PERSON, family, group),
                repository.links(AccountRepository.Link.ACCOUNT, family, group));
    }

    public List<AccountView> preview(UUID family, List<UUID> persons, List<UUID> accounts) {
        validateReferences(family, persons, accounts);
        return repository.resolve(family, persons, accounts);
    }

    void validateReferences(UUID family, List<UUID> persons, List<UUID> accounts) {
        unique(persons);
        unique(accounts);
        persons.forEach(id -> repository.require(AccountRepository.Entity.PERSON, family, id));
        accounts.forEach(id -> repository.require(AccountRepository.Entity.ACCOUNT, family, id));
    }

    static void unique(List<UUID> values) {
        if (values == null
                || values.stream().anyMatch(java.util.Objects::isNull)
                || new HashSet<>(values).size() != values.size())
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Le associazioni devono essere distinte e valide");
    }
}
