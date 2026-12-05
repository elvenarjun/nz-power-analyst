package nz.power.emi.load;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.junit.jupiter.api.Test;

class GenerationCsvTest {

	private static final String HEADER = "Site_Code,POC_Code,Nwk_Code,Gen_Code,Fuel_Code,Tech_Code,Trading_Date,"
			+ IntStream.rangeClosed(1, 50).mapToObj(i -> "TP" + i).collect(Collectors.joining(","));

	private static final DateWindow SEP_26_TO_27 = new DateWindow(LocalDate.of(2026, 9, 26), LocalDate.of(2026, 9, 27));

	@Test
	void unpivotsOneRowPerNonEmptyTradingPeriod() throws IOException {
		String csv = HEADER + "\n" + row("2026-09-26", 48) + "\n" + row("2026-09-27", 46) + "\n";

		List<String> out = transform(csv, SEP_26_TO_27);

		assertThat(out).hasSize(48 + 46);
		assertThat(out.getFirst())
			.isEqualTo("ARA,ARA2201,MRPL,aratiatia,Hydro,Hydro,2026-09-26,1,2026-09-25T12:00:00Z,1001,f.csv");
		assertThat(out.getLast())
			.isEqualTo("ARA,ARA2201,MRPL,aratiatia,Hydro,Hydro,2026-09-27,46,2026-09-27T10:30:00Z,1046,f.csv");
	}

	@Test
	void skipsDaysOutsideTheWindow() throws IOException {
		String csv = HEADER + "\n" + row("2026-09-25", 48) + "\n" + row("2026-09-26", 48) + "\n";

		assertThat(transform(csv, SEP_26_TO_27)).hasSize(48).allMatch(line -> line.contains(",2026-09-26,"));
	}

	@Test
	void failsLoudlyWhenAColumnIsMissing() {
		String csv = HEADER.replace("Gen_Code", "Generator") + "\n";

		assertThatThrownBy(() -> transform(csv, SEP_26_TO_27)).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("missing columns [Gen_Code]");
	}

	/** A wide row with kWh 1001, 1002, ... in the first {@code periods} TP columns, the rest empty. */
	private static String row(String date, int periods) {
		String values = IntStream.rangeClosed(1, 50)
			.mapToObj(tp -> tp <= periods ? String.valueOf(1000 + tp) : "")
			.collect(Collectors.joining(","));
		return "ARA,ARA2201,MRPL,aratiatia,Hydro,Hydro," + date + "," + values;
	}

	/** Runs the transformer; returns output lines with POSTGRESQL_CSV's quotes removed, for readable asserts. */
	private static List<String> transform(String csv, DateWindow window) throws IOException {
		StringWriter sink = new StringWriter();
		try (CSVPrinter out = new CSVPrinter(sink, CSVFormat.POSTGRESQL_CSV)) {
			new GenerationCsv().transform(new StringReader(csv), out, window, "f.csv");
		}
		return sink.toString().lines().map(line -> line.replace("\"", "")).toList();
	}

}
