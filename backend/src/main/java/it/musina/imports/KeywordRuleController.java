package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import io.swagger.v3.oas.annotations.Operation;
import it.musina.identity.MusinaPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/merchant-keyword-rules")
public class KeywordRuleController {
    private final MerchantCategoryService service;

    public KeywordRuleController(MerchantCategoryService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Regole a parole chiave della famiglia")
    public List<KeywordRule> list(@AuthenticationPrincipal MusinaPrincipal user) {
        return service.keywordRules(user.familyId());
    }

    @PutMapping
    @Operation(summary = "Crea o cambia una regola e la applica subito alle voci non manuali della famiglia")
    public KeywordRule save(@Valid @RequestBody KeywordRuleInput input, @AuthenticationPrincipal MusinaPrincipal user) {
        return service.saveKeywordRule(user.familyId(), user.id(), input);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Elimina una regola; le voci automatiche vengono riclassificate")
    public void delete(@RequestParam String keywords, @AuthenticationPrincipal MusinaPrincipal user) {
        service.deleteKeywordRule(user.familyId(), user.id(), keywords);
    }
}
