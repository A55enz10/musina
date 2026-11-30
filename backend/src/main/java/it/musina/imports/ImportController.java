package it.musina.imports;

import static it.musina.imports.ImportModels.*;
import io.swagger.v3.oas.annotations.Operation;
import it.musina.identity.MusinaPrincipal;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class ImportController {
    private final ImportService service;
    private final ImporterRegistry registry;
    public ImportController(ImportService service, ImporterRegistry registry) { this.service = service; this.registry = registry; }
    @GetMapping("/importers") @Operation(summary = "Elenca importer MPS per tracciato e versione")
    public List<ImporterView> importers() { return registry.descriptors(); }
    @PostMapping(value = "/accounts/{accountId}/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED) @Operation(summary = "Carica un estratto e prepara l'anteprima, senza creare movimenti")
    public BatchView upload(@PathVariable UUID accountId, @RequestParam String importerId, @RequestParam MultipartFile file,
                            @AuthenticationPrincipal MusinaPrincipal user) throws IOException {
        if (file.getSize() > MpsXlsxSupport.MAX_FILE) throw new ImportFailure("File oltre il limite di 5 MiB");
        return service.upload(user.familyId(), accountId, user.id(), importerId, file.getBytes());
    }
    @GetMapping("/imports") @Operation(summary = "Elenca solo le importazioni della famiglia, con filtro conto")
    public List<BatchView> list(@RequestParam(required = false) UUID accountId, @AuthenticationPrincipal MusinaPrincipal user) { return service.list(user.familyId(), accountId); }
    @GetMapping("/imports/{id}") @Operation(summary = "Legge anteprima, diagnostica e righe sorgenti protette")
    public BatchView batch(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) { return service.batch(user.familyId(), id); }
    @PostMapping("/imports/{id}/confirm") @Operation(summary = "Conferma atomicamente e una sola volta l'intero estratto valido")
    public BatchView confirm(@PathVariable UUID id, @Valid @RequestBody ConfirmInput input, @AuthenticationPrincipal MusinaPrincipal user) { return service.confirm(user.familyId(), id, input); }
    @DeleteMapping("/imports/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Operation(summary = "Elimina importazione, originale e movimenti privi di altra provenienza")
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) { service.delete(user.familyId(), id); }
    @GetMapping("/imports/{id}/original") @Operation(summary = "Scarica l'originale con autorizzazione sulla famiglia")
    public ResponseEntity<byte[]> original(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        Original original = service.original(user.familyId(), id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"estratto-" + id + "." + original.extension() + "\"")
                .body(original.bytes());
    }
    @GetMapping("/accounts/{id}/movements") @Operation(summary = "Pagina movimenti confermati, con data esplicita e righe senza data segnalate")
    public MovementPage movements(@PathVariable UUID id, @RequestParam(defaultValue = "BOOKING") DateKind dateKind,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID importId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.movements(user.familyId(), id, dateKind, from, to, importId, page, size);
    }
    @GetMapping("/accounts/{id}/activity") @Operation(summary = "Tutto lo storico del conto, filtrabile per entrate o uscite, con causale sorgente")
    public AccountActivityPage activity(@PathVariable UUID id, @RequestParam(defaultValue = "ALL") MovementDirection direction,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) DateKind dateKind, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) BankOperationType operationType,
            @RequestParam(required = false) UUID merchantCategoryId, @RequestParam(defaultValue = "false") boolean uncategorized,
            @RequestParam(required = false) String baseCategory,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.activity(user.familyId(), id, direction, page, size, dateKind, from, to, operationType, merchantCategoryId, uncategorized, baseCategory);
    }
    @PutMapping("/accounts/{accountId}/movements/{movementId}/operation-type") @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Conferma un tipo bancario manuale o ripristina il riconoscimento automatico, con controllo versione")
    public void classify(@PathVariable UUID accountId, @PathVariable UUID movementId, @Valid @RequestBody OperationTypeInput input,
                         @AuthenticationPrincipal MusinaPrincipal user) {
        service.classify(user.familyId(), accountId, movementId, user.id(), input);
    }
    @PutMapping("/accounts/{accountId}/movements/{movementId}/merchant-category") @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Assegna o rimuove la categoria merceologica di un POS/carta con controllo versione")
    public void categorize(@PathVariable UUID accountId, @PathVariable UUID movementId, @Valid @RequestBody MerchantCategoryAssignment input,
                           @AuthenticationPrincipal MusinaPrincipal user) {
        service.categorize(user.familyId(), accountId, movementId, user.id(), input);
    }
    @GetMapping("/imports/{id}/categories")
    public List<RowCategory> categories(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.rowCategories(user.familyId(), id);
    }
    @PostMapping("/imports/{id}/categories/resolve")
    @Operation(summary = "Ricalcola le categorie non manuali dell'anteprima con le associazioni correnti")
    public List<RowCategory> resolveCategories(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.resolvePreview(user.familyId(), id, user.id());
    }
    @GetMapping("/imports/{id}/rows/{position}/similar")
    public SimilarOccurrences similarRows(@PathVariable UUID id, @PathVariable int position, @RequestParam(required = false) String keywords, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.similarRowOccurrences(user.familyId(), id, position, keywords);
    }
    @PostMapping("/imports/{id}/rows/{position}/category/similar")
    public SimilarOccurrences assignSimilarRows(@PathVariable UUID id, @PathVariable int position, @Valid @RequestBody BulkCategoryAssignment input, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.categorizeSimilarRows(user.familyId(), id, position, user.id(), input);
    }
    @GetMapping("/accounts/{accountId}/movements/{movementId}/similar")
    public SimilarOccurrences similarMovements(@PathVariable UUID accountId, @PathVariable UUID movementId, @RequestParam(required = false) String keywords, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.similarMovementOccurrences(user.familyId(), accountId, movementId, keywords);
    }
    @PostMapping("/accounts/{accountId}/movements/{movementId}/merchant-category/similar")
    public SimilarOccurrences assignSimilarMovements(@PathVariable UUID accountId, @PathVariable UUID movementId, @Valid @RequestBody BulkCategoryAssignment input, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.categorizeSimilarMovements(user.familyId(), accountId, movementId, user.id(), input);
    }
    @PutMapping("/imports/{id}/rows/{position}/category") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void categorizeRow(@PathVariable UUID id, @PathVariable int position, @Valid @RequestBody MerchantCategoryAssignment input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        service.categorizeRow(user.familyId(), id, position, user.id(), input);
    }
}
