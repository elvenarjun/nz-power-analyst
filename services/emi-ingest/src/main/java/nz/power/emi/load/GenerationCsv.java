package nz.power.emi.load;

import java.io.IOException;
import java.io.Reader;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;

/**
 * YYYYMM_Generation_MD.csv is wide: one row per plant per day, with kWh in columns TP1..TP50.
 * On a normal day TP49 and TP50 are empty; on the day daylight saving starts TP47 to TP50 are.
 * This unpivots each row into one row per non-empty trading period.
 */
public class GenerationCsv implements CsvTransformer {

	private static final List<String> HEADERS = List.of("Site_Code", "POC_Code", "Nwk_Code", "Gen_Code",
			"Fuel_Code", "Tech_Code", "Trading_Date", "TP1");

	private static final Pattern TP_COLUMN = Pattern.compile("TP(\\d+)");

	@Override
	public long transform(Reader in, CSVPrinter out, DateWindow window, String sourceFile) throws IOException {
		long rows = 0;
		try (CSVParser parser = CsvTransformer.open(in, HEADERS)) {
			List<String> tpColumns = parser.getHeaderNames().stream().filter(h -> TP_COLUMN.matcher(h).matches()).toList();
			for (CSVRecord record : parser) {
				LocalDate date = LocalDate.parse(record.get("Trading_Date"));
				if (!window.contains(date)) {
					continue;
				}
				for (String column : tpColumns) {
					String kwh = record.get(column);
					if (kwh.isEmpty()) {
						continue;
					}
					int period = periodOf(column);
					out.printRecord(record.get("Site_Code"), record.get("POC_Code"), record.get("Nwk_Code"),
							record.get("Gen_Code"), record.get("Fuel_Code"), record.get("Tech_Code"), date, period,
							TradingPeriods.startUtc(date, period), kwh, sourceFile);
					rows++;
				}
			}
		}
		return rows;
	}

	private static int periodOf(String column) {
		Matcher m = TP_COLUMN.matcher(column);
		if (!m.matches()) {
			throw new IllegalArgumentException(column);
		}
		return Integer.parseInt(m.group(1));
	}

}
