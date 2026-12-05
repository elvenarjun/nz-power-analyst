package nz.power.emi.api;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import nz.power.emi.load.DateWindow;

/** Validates a from/to pair from a request, so a bad window is a 400, not a 500 or a huge query. */
final class Windows {

	/** About three years, the window the design doc plans to load. */
	static final int MAX_INGEST_DAYS = 1100;

	private Windows() {
	}

	static DateWindow of(LocalDate from, LocalDate to, int maxDays) {
		if (to.isBefore(from)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'to' (" + to + ") is before 'from' (" + from + ")");
		}
		long days = ChronoUnit.DAYS.between(from, to) + 1;
		if (days > maxDays) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Window is " + days + " days; at most " + maxDays + " allowed here");
		}
		return new DateWindow(from, to);
	}

}
