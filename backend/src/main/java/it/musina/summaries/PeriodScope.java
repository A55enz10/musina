package it.musina.summaries;

import it.musina.accounts.AccountModels.AccountView;
import it.musina.imports.ImportModels.DateKind;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Perimetro e periodo condivisi da riepilogo e report: date disponibili, data di riferimento predefinita, periodo
 * predefinito (ultimo mese con dati) e movimenti privi della data scelta. Nessun fallback silenzioso fra date.
 */
@Component
public class PeriodScope {
    public record AccountCoverage(UUID id, String name, boolean archived, long missingDate) {}

    public record Resolved(
            List<UUID> ids,
            DateKind kind,
            List<DateKind> available,
            LocalDate from,
            LocalDate to,
            List<AccountCoverage> coverage,
            long missingDate) {
        /** Colonna SQL della data scelta, da un insieme chiuso: mai testo dell'utente. */
        public String column() {
            return switch (kind) {
                case BOOKING -> "booking_date";
                case VALUE -> "value_date";
                case OPERATION -> "operation_date";
            };
        }
    }

    private record Dates(
            UUID account,
            long total,
            long booking,
            long value,
            long operation,
            LocalDate lastBooking,
            LocalDate lastValue,
            LocalDate lastOperation) {
        long count(DateKind kind) {
            return switch (kind) {
                case BOOKING -> booking;
                case VALUE -> value;
                case OPERATION -> operation;
            };
        }

        LocalDate last(DateKind kind) {
            return switch (kind) {
                case BOOKING -> lastBooking;
                case VALUE -> lastValue;
                case OPERATION -> lastOperation;
            };
        }
    }

    private final JdbcClient jdbc;

    public PeriodScope(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Resolved resolve(
            UUID family, List<AccountView> scope, DateKind requestedKind, LocalDate from, LocalDate to) {
        if ((from == null) != (to == null)
                || from != null && (from.isAfter(to) || from.getYear() < 1 || to.getYear() > 9999))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervallo di date non valido");
        List<UUID> ids = scope.stream().map(AccountView::id).distinct().toList();
        List<Dates> dates = ids.isEmpty()
                ? List.of()
                : jdbc.sql("""
                SELECT account_id, count(*) AS total, count(booking_date) AS booking, count(value_date) AS value,
                count(operation_date) AS operation, max(booking_date) AS last_booking, max(value_date) AS last_value,
                max(operation_date) AS last_operation FROM movements
                WHERE family_id=:family AND account_id IN (:ids) GROUP BY account_id
                """)
                        .param("family", family)
                        .param("ids", ids)
                        .query((rs, index) -> new Dates(
                                rs.getObject("account_id", UUID.class),
                                rs.getLong("total"),
                                rs.getLong("booking"),
                                rs.getLong("value"),
                                rs.getLong("operation"),
                                rs.getObject("last_booking", LocalDate.class),
                                rs.getObject("last_value", LocalDate.class),
                                rs.getObject("last_operation", LocalDate.class)))
                        .list();
        List<DateKind> available = Arrays.stream(DateKind.values())
                .filter(k -> dates.stream().anyMatch(d -> d.count(k) > 0))
                .toList();
        DateKind kind = requestedKind != null
                ? requestedKind
                : available.contains(DateKind.BOOKING)
                        ? DateKind.BOOKING
                        : available.contains(DateKind.OPERATION)
                                ? DateKind.OPERATION
                                : available.contains(DateKind.VALUE) ? DateKind.VALUE : DateKind.BOOKING;
        if (from == null) {
            YearMonth month = dates.stream()
                    .map(d -> d.last(kind))
                    .filter(Objects::nonNull)
                    .max(LocalDate::compareTo)
                    .map(YearMonth::from)
                    .orElseGet(() -> YearMonth.now(ZoneId.of("Europe/Rome")));
            from = month.atDay(1);
            to = month.atEndOfMonth();
        }
        List<AccountCoverage> coverage = scope.stream()
                .map(a -> new AccountCoverage(
                        a.id(),
                        a.name(),
                        a.archived(),
                        dates.stream()
                                .filter(d -> d.account().equals(a.id()))
                                .mapToLong(d -> d.total() - d.count(kind))
                                .sum()))
                .toList();
        return new Resolved(
                ids,
                kind,
                available,
                from,
                to,
                coverage,
                coverage.stream().mapToLong(AccountCoverage::missingDate).sum());
    }
}
