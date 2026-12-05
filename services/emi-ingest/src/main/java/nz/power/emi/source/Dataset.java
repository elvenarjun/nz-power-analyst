package nz.power.emi.source;

import java.net.URI;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

import nz.power.emi.load.CsvTransformer;
import nz.power.emi.load.GenerationCsv;
import nz.power.emi.load.PriceCsv;

/**
 * An EMI dataset published as one CSV per month, and the table it loads into.
 * Adding a dataset means adding a constant here, a {@link CsvTransformer} and a migration.
 */
public enum Dataset {

	FINAL_PRICES("/Wholesale/Datasets/DispatchAndPricing/FinalEnergyPrices/ByMonth/", "_FinalEnergyPrices.csv",
			"market.final_price",
			List.of("node_code", "trading_date", "trading_period", "period_start_utc", "price_nzd_mwh", "source_file"),
			List.of("node_code", "trading_date", "trading_period")),

	GENERATION_MD("/Wholesale/Datasets/Generation/Generation_MD/", "_Generation_MD.csv", "market.generation",
			List.of("site_code", "poc_code", "nwk_code", "gen_code", "fuel_code", "tech_code", "trading_date",
					"trading_period", "period_start_utc", "kwh", "source_file"),
			List.of("poc_code", "nwk_code", "gen_code", "trading_date", "trading_period"));

	private static final DateTimeFormatter YYYYMM = DateTimeFormatter.ofPattern("yyyyMM");

	private final String path;

	private final String fileSuffix;

	private final String table;

	private final List<String> columns;

	private final List<String> keyColumns;

	Dataset(String path, String fileSuffix, String table, List<String> columns, List<String> keyColumns) {
		this.path = path;
		this.fileSuffix = fileSuffix;
		this.table = table;
		this.columns = columns;
		this.keyColumns = keyColumns;
	}

	/** The monthly file, e.g. 202609_FinalEnergyPrices.csv, and its URL on EMI. */
	public EmiFile file(URI baseUrl, YearMonth month) {
		String name = month.format(YYYYMM) + fileSuffix;
		return new EmiFile(this, month, name, baseUrl.resolve(path + name));
	}

	public CsvTransformer transformer() {
		return switch (this) {
			case FINAL_PRICES -> new PriceCsv();
			case GENERATION_MD -> new GenerationCsv();
		};
	}

	/** Target table, schema-qualified. */
	public String table() {
		return table;
	}

	/** Columns in the order the transformer writes them. */
	public List<String> columns() {
		return columns;
	}

	/** The natural key: the primary key used for upserts. */
	public List<String> keyColumns() {
		return keyColumns;
	}

}
