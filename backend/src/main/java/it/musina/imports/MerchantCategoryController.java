package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import io.swagger.v3.oas.annotations.Operation;
import it.musina.identity.MusinaPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/merchant-categories")
public class MerchantCategoryController {
    private final MerchantCategoryService service;

    public MerchantCategoryController(MerchantCategoryService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Categorie merceologiche personalizzate della famiglia")
    public List<MerchantCategory> list(
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.list(user.familyId(), includeArchived);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crea una categoria merceologica, riusando il nome già presente nella famiglia")
    public MerchantCategory create(
            @Valid @RequestBody MerchantCategoryInput input, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.create(user.familyId(), user.id(), input);
    }

    @PutMapping("/{id}/nature")
    @Operation(summary = "Cambia la natura economica della categoria, usata dal report")
    public MerchantCategory updateNature(
            @PathVariable UUID id,
            @Valid @RequestBody CategoryNatureInput input,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.updateNature(user.familyId(), id, input);
    }

    @PostMapping("/reclassify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Ricalcola la classificazione automatica della famiglia; le scelte manuali restano")
    public void reclassify(@AuthenticationPrincipal MusinaPrincipal user) {
        service.reclassify(user.familyId(), user.id());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary =
                    "Cancella le categorie inutilizzate; rende non selezionabili quelle assegnate, anche nelle sottocategorie")
    public void remove(@PathVariable UUID id, @AuthenticationPrincipal MusinaPrincipal user) {
        service.remove(user.familyId(), id);
    }
}
