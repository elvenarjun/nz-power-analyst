package nz.power.emi.load;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/** An inclusive range of NZ trading dates. */
public record DateWindow(LocalDate from, LocalDate to) {

	public DateWindow {
		if (to.isBefore(from)) {
			throw new IllegalArgumentException("window ends before it starts: " + from + ".." + to);
		}
	}

	public boolean contains(LocalDate date) {
		return !date.isBefore(from) && !date.isAfter(to);
	}

	public boolean covers(DateWindow other) {
		return !other.from.isBefore(from) && !other.to.isAfter(to);
	}

	/** The months this window touches, in order. EMI publishes one file per month. */
	public List<YearMonth> months() {
		List<YearMonth> months = new ArrayList<>();
		for (YearMonth m = YearMonth.from(from); !m.isAfter(YearMonth.from(to)); m = m.plusMonths(1)) {
			months.add(m);
		}
		return months;
	}

	/** The part of this window inside one month. Only call with a month from {@link #months()}. */
	public DateWindow within(YearMonth month) {
		LocalDate start = from.isAfter(month.atDay(1)) ? from : month.atDay(1);
		LocalDate end = to.isBefore(month.atEndOfMonth()) ? to : month.atEndOfMonth();
		return new DateWindow(start, end);
	}

}
