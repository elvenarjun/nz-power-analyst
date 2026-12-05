package nz.power.emi.load;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;

/**
 * Turns one EMI CSV into rows for a target table, in that table's column order.
 * Columns are found by header name, so a reordered file still loads and a renamed or
 * missing column fails loudly instead of loading the wrong data.
 */
public interface CsvTransformer {

	/**
	 * Reads {@code in}, keeps rows whose trading date is inside {@code window}, and writes them to {@code out}.
	 * @return the number of rows written
	 */
	long transform(Reader in, CSVPrinter out, DateWindow window, String sourceFile) throws IOException;

	/** Opens a CSV whose first line is the header, and checks the required columns are present. */
	static CSVParser open(Reader in, List<String> requiredHeaders) throws IOException {
		CSVParser parser = CSVFormat.DEFAULT.builder()
			.setHeader()
			.setSkipHeaderRecord(true)
			.setTrim(true)
			.get()
			.parse(in);
		List<String> missing = new ArrayList<>(requiredHeaders);
		missing.removeAll(parser.getHeaderNames());
		if (!missing.isEmpty()) {
			throw new IllegalStateException(
					"EMI file layout changed: missing columns " + missing + ", found " + parser.getHeaderNames());
		}
		return parser;
	}

}
