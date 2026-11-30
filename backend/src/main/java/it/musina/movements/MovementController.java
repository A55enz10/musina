package it.musina.movements;

import static it.musina.imports.ImportModels.*;

import io.swagger.v3.oas.annotations.Operation;
import it.musina.identity.MusinaPrincipal;
import it.musina.imports.BankOperationType;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Movimenti confermati di un conto: consultazione, tipo bancario e categorie. URL invariati. */
@RestController
@RequestMapping("/api")
public class MovementController {
    private final MovementQueryService queries;
    private final MovementCategorizationService categories;

    public MovementController(MovementQueryService queries, MovementCategorizationService categories) {
        this.queries = queries;
        this.categories = categories;
    }

    @GetMapping("/accounts/{id}/movements")
    @Operation(summary = "Pagina movimenti confermati, con data esplicita e righe senza data segnalate")
    public MovementPage movements(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "BOOKING") DateKind dateKind,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID importId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return queries.movements(user.familyId(), id, dateKind, from, to, importId, page, size);
    }

    @GetMapping("/accounts/{id}/activity")
    @Operation(summary = "Tutto lo storico del conto, filtrabile per entrate o uscite, con causale sorgente")
    public AccountActivityPage activity(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "ALL") MovementDirection direction,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) DateKind dateKind,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) BankOperationType operationType,
            @RequestParam(required = false) UUID merchantCategoryId,
            @RequestParam(defaultValue = "false") boolean uncategorized,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return queries.activity(
                user.familyId(),
                id,
                direction,
                page,
                size,
                dateKind,
                from,
                to,
                operationType,
                merchantCategoryId,
                uncategorized);
    }

    @PutMapping("/accounts/{accountId}/movements/{movementId}/operation-type")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary =
                    "Conferma un tipo bancario manuale o ripristina il riconoscimento automatico, con controllo versione")
    public void classify(
            @PathVariable UUID accountId,
            @PathVariable UUID movementId,
            @Valid @RequestBody OperationTypeInput input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        categories.classify(user.familyId(), accountId, movementId, user.id(), input);
    }

    @PutMapping("/accounts/{accountId}/movements/{movementId}/merchant-category")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Assegna o rimuove la categoria merceologica di un POS/carta con controllo versione")
    public void categorize(
            @PathVariable UUID accountId,
            @PathVariable UUID movementId,
            @Valid @RequestBody MerchantCategoryAssignment input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        categories.categorize(user.familyId(), accountId, movementId, user.id(), input);
    }

    @GetMapping("/accounts/{accountId}/movements/{movementId}/similar")
    public SimilarOccurrences similarMovements(
            @PathVariable UUID accountId,
            @PathVariable UUID movementId,
            @RequestParam(required = false) String keywords,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return categories.similarMovementOccurrences(user.familyId(), accountId, movementId, keywords);
    }

    @PostMapping("/accounts/{accountId}/movements/{movementId}/merchant-category/similar")
    public SimilarOccurrences assignSimilarMovements(
            @PathVariable UUID accountId,
            @PathVariable UUID movementId,
            @Valid @RequestBody BulkCategoryAssignment input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return categories.categorizeSimilarMovements(user.familyId(), accountId, movementId, user.id(), input);
    }
}
