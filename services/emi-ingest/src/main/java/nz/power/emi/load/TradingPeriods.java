package nz.power.emi.load;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * NZ wholesale market trading periods: consecutive 30-minute periods numbered from
 * local midnight. Most days have 48; the day daylight saving starts has 46 (the clock
 * skips 02:00 to 03:00) and the day it ends has 50 (02:00 to 03:00 happens twice).
 *
 * <p>Counting in elapsed time from the instant of local midnight gives the right answer
 * on all three kinds of day, with no special cases.
 */
public final class TradingPeriods {

	public static final ZoneId NZ = ZoneId.of("Pacific/Auckland");

	private static final Duration PERIOD = Duration.ofMinutes(30);

	private TradingPeriods() {
	}

	/** 48 on a normal day, 46 or 50 on a daylight saving change day. */
	public static int periodsIn(LocalDate tradingDate) {
		Duration dayLength = Duration.between(tradingDate.atStartOfDay(NZ), tradingDate.plusDays(1).atStartOfDay(NZ));
		return (int) dayLength.dividedBy(PERIOD);
	}

	/** The UTC instant a trading period starts. Fails for a period the day does not have. */
	public static Instant startUtc(LocalDate tradingDate, int tradingPeriod) {
		int periods = periodsIn(tradingDate);
		if (tradingPeriod < 1 || tradingPeriod > periods) {
			throw new IllegalArgumentException(
					"trading period " + tradingPeriod + " does not exist on " + tradingDate + " (" + periods + " periods)");
		}
		return tradingDate.atStartOfDay(NZ).toInstant().plus(PERIOD.multipliedBy(tradingPeriod - 1L));
	}

}
