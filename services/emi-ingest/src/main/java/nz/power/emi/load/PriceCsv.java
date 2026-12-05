package nz.power.emi.load;

import java.io.IOException;
import java.io.Reader;
import java.time.LocalDate;
import java.util.List;

import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;

/**
 * YYYYMM_FinalEnergyPrices.csv is already one row per node per trading period:
 * {@code TradingDate,TradingPeriod,PointOfConnection,DollarsPerMegawattHour}.
 * This adds the UTC start time and the source file name.
 */
public class PriceCsv implements CsvTransformer {

	private static final List<String> HEADERS = List.of("TradingDate", "TradingPeriod", "PointOfConnection",
			"DollarsPerMegawattHour");

	@Override
	public long transform(Reader in, CSVPrinter out, DateWindow window, String sourceFile) throws IOException {
		long rows = 0;
		try (CSVParser parser = CsvTransformer.open(in, HEADERS)) {
			for (CSVRecord record : parser) {
				LocalDate date = LocalDate.parse(record.get("TradingDate"));
				if (!window.contains(date)) {
					continue;
				}
				int period = Integer.parseInt(record.get("TradingPeriod"));
				out.printRecord(record.get("PointOfConnection"), date, period, TradingPeriods.startUtc(date, period),
						record.get("DollarsPerMegawattHour"), sourceFile);
				rows++;
			}
		}
		return rows;
	}

}
