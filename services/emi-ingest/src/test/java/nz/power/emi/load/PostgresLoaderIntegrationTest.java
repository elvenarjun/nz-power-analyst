package nz.power.emi.load;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import nz.power.emi.TestcontainersConfiguration;
import nz.power.emi.load.PostgresLoader.LoadResult;
import nz.power.emi.source.Dataset;

/**
 * Loads trimmed real EMI files (26-28 Sep 2026, which includes the 46-period daylight saving day)
 * into a throwaway Postgres 17 container, through Flyway's real schema.
 */
@SpringBootTest(properties = "spring.batch.job.enabled=false")
@Import(TestcontainersConfiguration.class)
class PostgresLoaderIntegrationTest {

	private static final YearMonth SEP = YearMonth.of(2026, 9);

	private static final DateWindow WINDOW = new DateWindow(LocalDate.of(2026, 9, 26), LocalDate.of(2026, 9, 28));

	private static final Path PRICES = Path.of("src/test/resources/emi/202609_FinalEnergyPrices_sample.csv");

	private static final Path GENERATION = Path.of("src/test/resources/emi/202609_Generation_MD_sample.csv");

	@Autowired
	PostgresLoader loader;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void emptyTables() {
		jdbc.sql("truncate market.final_price, market.generation").update();
	}

	@Test
	void loadsPricesAndHandlesTheDaylightSavingDay() {
		LoadResult result = loader.load(Dataset.FINAL_PRICES, SEP, PRICES, WINDOW, "sample.csv");

		// 2 nodes x (48 + 46 + 48) periods.
		assertThat(result).isEqualTo(new LoadResult(284, 284));
		assertThat(jdbc.sql("""
				select count(*) from market.final_price where node_code = 'HAY2201' and trading_date = '2026-09-27'
				""").query(Long.class).single()).isEqualTo(46);
		// Checked by hand against the CSV: mean of the 46 Haywards prices on 27 Sep.
		assertThat(jdbc.sql("""
				select round(avg(price_nzd_mwh), 2) from market.final_price
				where node_code = 'HAY2201' and trading_date = '2026-09-27'
				""").query(BigDecimal.class).single()).isEqualByComparingTo("63.09");
	}

	@Test
	void unpivotsGeneration() {
		LoadResult result = loader.load(Dataset.GENERATION_MD, SEP, GENERATION, WINDOW, "sample.csv");

		// Arapuni reports 3 rows a day (2 connection points, 2 networks): 3 x (48 + 46 + 48).
		assertThat(result).isEqualTo(new LoadResult(426, 426));
	}

	@Test
	void reloadingTheSameFileChangesNothing() {
		loader.load(Dataset.FINAL_PRICES, SEP, PRICES, WINDOW, "sample.csv");

		LoadResult again = loader.load(Dataset.FINAL_PRICES, SEP, PRICES, WINDOW, "sample.csv");

		assertThat(again).isEqualTo(new LoadResult(284, 0));
		assertThat(jdbc.sql("select count(*) from market.final_price").query(Long.class).single()).isEqualTo(284);
	}

	@Test
	void aRepublishedValueIsUpdatedInPlace(@TempDir Path tmp) throws Exception {
		loader.load(Dataset.FINAL_PRICES, SEP, PRICES, WINDOW, "sample.csv");
		Path republished = tmp.resolve("republished.csv");
		Files.writeString(republished, """
				TradingDate,TradingPeriod,PointOfConnection,DollarsPerMegawattHour
				2026-09-27,5,HAY2201,999.99
				""");

		LoadResult result = loader.load(Dataset.FINAL_PRICES, SEP, republished, WINDOW, "republished.csv");

		assertThat(result).isEqualTo(new LoadResult(1, 1));
		assertThat(jdbc.sql("""
				select price_nzd_mwh from market.final_price
				where node_code = 'HAY2201' and trading_date = '2026-09-27' and trading_period = 5
				""").query(BigDecimal.class).single()).isEqualByComparingTo("999.99");
	}

}
