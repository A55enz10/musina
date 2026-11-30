package it.musina.reports;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ReportPeriodTest {
    @Test
    void previousPeriodKeepsWholeMonthsAndLeapYears() {
        assertThat(ReportService.previousPeriod(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 31)))
                .containsExactly(LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 28));
        assertThat(ReportService.previousPeriod(LocalDate.of(2024, 3, 1), LocalDate.of(2024, 3, 31)))
                .containsExactly(LocalDate.of(2024, 2, 1), LocalDate.of(2024, 2, 29));
        assertThat(ReportService.previousPeriod(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31)))
                .containsExactly(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31));
    }

    @Test
    void previousPeriodOfCustomRangeHasSameLength() {
        assertThat(ReportService.previousPeriod(LocalDate.of(2025, 2, 10), LocalDate.of(2025, 2, 19)))
                .containsExactly(LocalDate.of(2025, 1, 31), LocalDate.of(2025, 2, 9));
    }
}
