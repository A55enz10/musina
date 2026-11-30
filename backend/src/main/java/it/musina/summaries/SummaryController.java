package it.musina.summaries;

import io.swagger.v3.oas.annotations.Operation;
import it.musina.identity.MusinaPrincipal;
import it.musina.imports.ImportModels.DateKind;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class SummaryController {
    private final SummaryService service;

    public SummaryController(SummaryService service) {
        this.service = service;
    }

    @GetMapping("/accounts/{id}/summary")
    @Operation(summary = "Riepilogo di cassa mensile di un conto della famiglia")
    public SummaryService.Summary account(
            @PathVariable UUID id,
            @RequestParam(required = false) DateKind dateKind,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.account(user.familyId(), id, dateKind, from, to);
    }

    @GetMapping("/groups/{id}/summary")
    @Operation(summary = "Riepilogo di cassa del perimetro corrente di un gruppo, senza duplicati")
    public SummaryService.Summary group(
            @PathVariable UUID id,
            @RequestParam(required = false) DateKind dateKind,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.group(user.familyId(), id, dateKind, from, to);
    }
}
