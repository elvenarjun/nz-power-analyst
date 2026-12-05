package nz.power.emi.load;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class TradingPeriodsTest {

	private static final LocalDate NORMAL_DAY = LocalDate.of(2026, 9, 26);

	private static final LocalDate DST_STARTS = LocalDate.of(2026, 9, 27); // 02:00 NZST -> 03:00 NZDT

	private static final LocalDate DST_ENDS = LocalDate.of(2026, 4, 5); // 03:00 NZDT -> 02:00 NZST

	@Test
	void countsPeriodsPerDay() {
		assertThat(TradingPeriods.periodsIn(NORMAL_DAY)).isEqualTo(48);
		assertThat(TradingPeriods.periodsIn(DST_STARTS)).isEqualTo(46);
		assertThat(TradingPeriods.periodsIn(DST_ENDS)).isEqualTo(50);
	}

	@Test
	void periodsStayThirtyMinutesApartInUtcAcrossTheClockChange() {
		// Local midnight on 27 Sep is still NZST (UTC+12).
		assertThat(TradingPeriods.startUtc(DST_STARTS, 1)).isEqualTo(Instant.parse("2026-09-26T12:00:00Z"));
		// TP4 starts 01:30 NZST; TP5 starts 30 minutes later, which the clock shows as 03:00 NZDT.
		assertThat(TradingPeriods.startUtc(DST_STARTS, 4)).isEqualTo(Instant.parse("2026-09-26T13:30:00Z"));
		assertThat(TradingPeriods.startUtc(DST_STARTS, 5)).isEqualTo(Instant.parse("2026-09-26T14:00:00Z"));
		// The last period starts at 23:30 NZDT (UTC+13).
		assertThat(TradingPeriods.startUtc(DST_STARTS, 46)).isEqualTo(Instant.parse("2026-09-27T10:30:00Z"));
	}

	@Test
	void theRepeatedHourGetsItsOwnPeriodsWhenDaylightSavingEnds() {
		// 02:00-03:00 happens twice on 5 Apr: first as NZDT (TP5-6), then as NZST (TP7-8).
		assertThat(TradingPeriods.startUtc(DST_ENDS, 5)).isEqualTo(Instant.parse("2026-04-04T13:00:00Z"));
		assertThat(TradingPeriods.startUtc(DST_ENDS, 7)).isEqualTo(Instant.parse("2026-04-04T14:00:00Z"));
		assertThat(TradingPeriods.startUtc(DST_ENDS, 50)).isEqualTo(Instant.parse("2026-04-05T11:30:00Z"));
	}

	@Test
	void rejectsAPeriodTheDayDoesNotHave() {
		assertThatThrownBy(() -> TradingPeriods.startUtc(DST_STARTS, 47)).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("46 periods");
		assertThatThrownBy(() -> TradingPeriods.startUtc(NORMAL_DAY, 0)).isInstanceOf(IllegalArgumentException.class);
	}

}
