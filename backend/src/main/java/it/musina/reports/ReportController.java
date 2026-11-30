package it.musina.reports;

import io.swagger.v3.oas.annotations.Operation;
import it.musina.identity.MusinaPrincipal;
import it.musina.imports.CategoryNature;
import it.musina.imports.ImportModels.DateKind;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports/{type:accounts|groups}/{id}")
public class ReportController {
    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Report economico di conto o gruppo: entrate, uscite, differenza, andamento e consumi")
    public ReportService.Report report(
            @PathVariable String type,
            @PathVariable UUID id,
            @RequestParam(required = false) DateKind dateKind,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.report(user.familyId(), type, id, dateKind, from, to);
    }

    @GetMapping("/movements")
    @Operation(summary = "Movimenti che compongono una voce del report, con gli stessi filtri e la stessa data")
    public ReportService.ReportMovementPage movements(
            @PathVariable String type,
            @PathVariable UUID id,
            @RequestParam(required = false) DateKind dateKind,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) CategoryNature nature,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "false") boolean uncategorized,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @AuthenticationPrincipal MusinaPrincipal user) {
        return service.movements(
                user.familyId(), type, id, dateKind, from, to, nature, categoryId, uncategorized, page, size);
    }
}
