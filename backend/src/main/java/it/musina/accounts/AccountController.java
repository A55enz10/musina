package it.musina.accounts;

import static it.musina.accounts.AccountModels.*;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import it.musina.identity.MusinaPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@ApiResponses({
    @ApiResponse(responseCode = "401", description = "Accesso richiesto"),
    @ApiResponse(responseCode = "403", description = "CSRF mancante o non valido"),
    @ApiResponse(responseCode = "404", description = "Risorsa non trovata nella famiglia"),
    @ApiResponse(responseCode = "400", description = "Dati o associazioni non validi"),
    @ApiResponse(responseCode = "409", description = "Conflitto di integrità o scrittura concorrente")
})
public class AccountController {
    private final AccountService service;
    private final GroupAccountResolver resolver;

    public AccountController(AccountService service, GroupAccountResolver resolver) {
        this.service = service;
        this.resolver = resolver;
    }

    @GetMapping("/persons")
    @Operation(summary = "Elenca le persone della famiglia, inclusi gli archiviati")
    public List<PersonView> persons(@AuthenticationPrincipal MusinaPrincipal user) {
        return service.persons(user.familyId());
    }

    @GetMapping("/persons/{id}")
    @Operation(summary = "Legge una persona della famiglia")
    public PersonView person(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.person(user.familyId(), id);
    }

    @PostMapping("/persons")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crea una persona distinta dall'utente di accesso")
    public PersonView createPerson(
            @Valid @RequestBody PersonInput input, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.savePerson(user.familyId(), null, input);
    }

    @PutMapping("/persons/{id}")
    @Operation(summary = "Modifica o archivia una persona senza perdere associazioni")
    public PersonView updatePerson(
            @PathVariable UUID id,
            @Valid @RequestBody PersonInput input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.savePerson(user.familyId(), id, input);
    }

    @DeleteMapping("/persons/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Elimina una persona solo se non è titolare di conti")
    public void deletePerson(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        service.deletePerson(user.familyId(), id);
    }

    @GetMapping("/accounts")
    @Operation(summary = "Elenca i conti della famiglia con titolari")
    public List<AccountView> accounts(@AuthenticationPrincipal MusinaPrincipal user) {
        return service.accounts(user.familyId());
    }

    @GetMapping("/accounts/{id}")
    @Operation(summary = "Legge un conto della famiglia")
    public AccountView account(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.account(user.familyId(), id);
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crea atomicamente conto e titolarità")
    public AccountView createAccount(
            @Valid @RequestBody AccountInput input, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.saveAccount(user.familyId(), null, input);
    }

    @PutMapping("/accounts/{id}")
    @Operation(summary = "Sostituisce atomicamente dati e titolari del conto")
    public AccountView updateAccount(
            @PathVariable UUID id,
            @Valid @RequestBody AccountInput input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.saveAccount(user.familyId(), id, input);
    }

    @DeleteMapping("/accounts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Elimina definitivamente conto, importazioni, originali e movimenti")
    public void deleteAccount(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        service.deleteAccount(user.familyId(), id);
    }

    @GetMapping("/groups")
    @Operation(summary = "Elenca i gruppi con conti effettivi risolti al momento")
    public List<GroupView> groups(@AuthenticationPrincipal MusinaPrincipal user) {
        return service.groups(user.familyId());
    }

    @GetMapping("/groups/{id}")
    @Operation(summary = "Legge il gruppo e la composizione attuale valida per tutto lo storico")
    public GroupView group(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.group(user.familyId(), id);
    }

    @PostMapping("/groups")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crea un gruppo di persone e conti espliciti, senza annidamento")
    public GroupView createGroup(@Valid @RequestBody GroupInput input, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.saveGroup(user.familyId(), null, input);
    }

    @PutMapping("/groups/{id}")
    @Operation(summary = "Sostituisce atomicamente le associazioni esplicite del gruppo")
    public GroupView updateGroup(
            @PathVariable UUID id,
            @Valid @RequestBody GroupInput input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.saveGroup(user.familyId(), id, input);
    }

    @DeleteMapping("/groups/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Elimina il gruppo conservando persone, conti e movimenti")
    public void deleteGroup(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        service.deleteGroup(user.familyId(), id);
    }

    @PostMapping("/groups/preview")
    @Operation(summary = "Anteprima backend dei conti effettivi senza salvare")
    public List<AccountView> preview(
            @Valid @RequestBody PreviewInput input, @AuthenticationPrincipal MusinaPrincipal user) {
        return resolver.preview(user.familyId(), input.personIds(), input.accountIds());
    }

    @GetMapping("/groups/{id}/accounts")
    @Operation(summary = "Risolve i conti distinti del gruppo, inclusi gli archiviati")
    public List<AccountView> effective(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        return resolver.resolve(user.familyId(), id);
    }
}
