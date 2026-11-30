package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import io.swagger.v3.oas.annotations.Operation;
import it.musina.identity.MusinaPrincipal;
import jakarta.validation.Valid;
import java.io.IOException;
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
    private final PreviewCategorizationService previews;

    public ImportController(ImportService service, ImporterRegistry registry, PreviewCategorizationService previews) {
        this.service = service;
        this.registry = registry;
        this.previews = previews;
    }

    @GetMapping("/importers")
    @Operation(summary = "Elenca importer MPS per tracciato e versione")
    public List<ImporterView> importers() {
        return registry.descriptors();
    }

    @PostMapping(value = "/accounts/{accountId}/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Carica un estratto e prepara l'anteprima, senza creare movimenti")
    public BatchView upload(
            @PathVariable UUID accountId,
            @RequestParam String importerId,
            @RequestParam MultipartFile file,
            @AuthenticationPrincipal MusinaPrincipal user)
            throws IOException {
        if (file.getSize() > MpsXlsxSupport.MAX_FILE) throw new ImportFailure("File oltre il limite di 5 MiB");
        return service.upload(user.familyId(), accountId, user.id(), importerId, file.getBytes());
    }

    @GetMapping("/imports")
    @Operation(summary = "Elenca solo le importazioni della famiglia, con filtro conto")
    public List<BatchView> list(
            @RequestParam(required = false) UUID accountId, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.list(user.familyId(), accountId);
    }

    @GetMapping("/imports/{id}")
    @Operation(summary = "Legge anteprima, diagnostica e righe sorgenti protette")
    public BatchView batch(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.batch(user.familyId(), id);
    }

    @PostMapping("/imports/{id}/confirm")
    @Operation(summary = "Conferma atomicamente e una sola volta l'intero estratto valido")
    public BatchView confirm(
            @PathVariable UUID id,
            @Valid @RequestBody ConfirmInput input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.confirm(user.familyId(), id, input);
    }

    @DeleteMapping("/imports/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Elimina importazione, originale e movimenti privi di altra provenienza")
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        service.delete(user.familyId(), id);
    }

    @GetMapping("/imports/{id}/original")
    @Operation(summary = "Scarica l'originale con autorizzazione sulla famiglia")
    public ResponseEntity<byte[]> original(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        Original original = service.original(user.familyId(), id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .cacheControl(CacheControl.noStore())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"estratto-" + id + "." + original.extension() + "\"")
                .body(original.bytes());
    }

    @GetMapping("/imports/{id}/categories")
    public List<RowCategory> categories(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        return previews.rowCategories(user.familyId(), id);
    }

    @PostMapping("/imports/{id}/categories/resolve")
    @Operation(summary = "Ricalcola le categorie non manuali dell'anteprima con le associazioni correnti")
    public List<RowCategory> resolveCategories(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        return previews.resolvePreview(user.familyId(), id, user.id());
    }

    @GetMapping("/imports/{id}/rows/{position}/similar")
    public SimilarOccurrences similarRows(
            @PathVariable UUID id,
            @PathVariable int position,
            @RequestParam(required = false) String keywords,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return previews.similarRowOccurrences(user.familyId(), id, position, keywords);
    }

    @PostMapping("/imports/{id}/rows/{position}/category/similar")
    public SimilarOccurrences assignSimilarRows(
            @PathVariable UUID id,
            @PathVariable int position,
            @Valid @RequestBody BulkCategoryAssignment input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return previews.categorizeSimilarRows(user.familyId(), id, position, user.id(), input);
    }

    @PutMapping("/imports/{id}/rows/{position}/category")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void categorizeRow(
            @PathVariable UUID id,
            @PathVariable int position,
            @Valid @RequestBody MerchantCategoryAssignment input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        previews.categorizeRow(user.familyId(), id, position, user.id(), input);
    }
}
