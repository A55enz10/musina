package it.musina.accounts;

import static it.musina.accounts.AccountModels.*;
import static it.musina.accounts.AccountRepository.Entity.*;
import static it.musina.accounts.AccountRepository.Link.OWNER;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AccountService {
    private final AccountRepository repository;
    private final GroupAccountResolver resolver;

    public AccountService(AccountRepository repository, GroupAccountResolver resolver) {
        this.repository = repository;
        this.resolver = resolver;
    }

    public List<PersonView> persons(UUID family) {
        return repository.persons(family);
    }

    public PersonView person(UUID family, UUID id) {
        return repository.person(family, id);
    }

    public List<AccountView> accounts(UUID family) {
        return repository.accounts(family);
    }

    public AccountView account(UUID family, UUID id) {
        return repository.account(family, id);
    }

    public List<GroupView> groups(UUID family) {
        return repository.groupIds(family).stream().map(id -> group(family, id)).toList();
    }

    public GroupView group(UUID family, UUID id) {
        return repository.group(family, id, resolver.resolve(family, id));
    }

    @Transactional
    public PersonView savePerson(UUID family, UUID id, PersonInput input) {
        repository.lockFamily(family);
        boolean create = id == null;
        if (create) id = UUID.randomUUID();
        else repository.require(PERSON, family, id);
        repository.save(PERSON, family, id, input.name(), input.archived(), create);
        return person(family, id);
    }

    @Transactional
    public AccountView saveAccount(UUID family, UUID id, AccountInput input) {
        repository.lockFamily(family);
        boolean create = id == null;
        if (create) id = UUID.randomUUID();
        else repository.require(ACCOUNT, family, id);
        GroupAccountResolver.unique(input.ownerIds());
        int size = input.ownerIds().size();
        if ((input.ownershipType() == OwnershipType.PERSONAL && size != 1)
                || (input.ownershipType() == OwnershipType.JOINT && size < 2))
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Personale: un titolare. Cointestato: almeno due titolari.");
        input.ownerIds().forEach(owner -> repository.require(PERSON, family, owner));
        repository.saveAccount(family, id, input, create);
        repository.replace(OWNER, family, id, input.ownerIds());
        return account(family, id);
    }

    @Transactional
    public GroupView saveGroup(UUID family, UUID id, GroupInput input) {
        repository.lockFamily(family);
        boolean create = id == null;
        if (create) id = UUID.randomUUID();
        else repository.require(GROUP, family, id);
        resolver.validateReferences(family, input.personIds(), input.accountIds());
        repository.save(GROUP, family, id, input.name(), input.archived(), create);
        repository.replace(AccountRepository.Link.PERSON, family, id, input.personIds());
        repository.replace(AccountRepository.Link.ACCOUNT, family, id, input.accountIds());
        return group(family, id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteAccount(UUID family, UUID id) {
        repository.lockFamily(family);
        repository.lockAccount(family, id);
        repository.deleteAccount(family, id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deletePerson(UUID family, UUID id) {
        repository.lockFamily(family);
        repository.require(PERSON, family, id);
        if (repository.hasOwnedAccounts(family, id))
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "La persona è titolare di conti. Elimina prima i suoi conti, anche se archiviati o cointestati.");
        repository.deletePerson(family, id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteGroup(UUID family, UUID id) {
        repository.lockFamily(family);
        repository.require(GROUP, family, id);
        repository.deleteGroup(family, id);
    }
}
