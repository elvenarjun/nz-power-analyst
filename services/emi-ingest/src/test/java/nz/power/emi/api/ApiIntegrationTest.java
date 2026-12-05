package nz.power.emi.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import nz.power.emi.TestcontainersConfiguration;
import nz.power.emi.load.DateWindow;
import nz.power.emi.load.PostgresLoader;
import nz.power.emi.source.Dataset;

/** The read API over the trimmed September 2026 sample files, plus window validation and the OpenAPI doc. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ApiIntegrationTest {

	private static final DateWindow WINDOW = new DateWindow(LocalDate.of(2026, 9, 26), LocalDate.of(2026, 9, 28));

	@Autowired
	MockMvc mvc;

	@Autowired
	PostgresLoader loader;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void loadSamples() {
		jdbc.sql("truncate market.final_price, market.generation").update();
		YearMonth sep = YearMonth.of(2026, 9);
		loader.load(Dataset.FINAL_PRICES, sep, Path.of("src/test/resources/emi/202609_FinalEnergyPrices_sample.csv"),
				WINDOW, "sample.csv");
		loader.load(Dataset.GENERATION_MD, sep, Path.of("src/test/resources/emi/202609_Generation_MD_sample.csv"),
				WINDOW, "sample.csv");
	}

	@Test
	void dailyPricesHave46PeriodsOnTheDaylightSavingDay() throws Exception {
		mvc.perform(get("/api/prices/daily").param("node", "HAY2201").param("from", "2026-09-26").param("to", "2026-09-28"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(3))
			.andExpect(jsonPath("$[1].tradingDate").value("2026-09-27"))
			.andExpect(jsonPath("$[1].periods").value(46));
	}

	@Test
	void halfHourlyPricesForOneDay() throws Exception {
		mvc.perform(get("/api/prices").param("node", "HAY2201").param("from", "2026-09-26").param("to", "2026-09-26"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(48))
			.andExpect(jsonPath("$[0].tradingPeriod").value(1));
	}

	@Test
	void nodesAndGeneration() throws Exception {
		mvc.perform(get("/api/nodes")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
		mvc.perform(get("/api/generation/daily-mix").param("from", "2026-09-26").param("to", "2026-09-28"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].mwh").isNumber());
		mvc.perform(get("/api/generation/plants").param("from", "2026-09-26").param("to", "2026-09-28"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].genCode").isString());
	}

	@Test
	void rejectsABackwardsOrTooLongWindow() throws Exception {
		mvc.perform(get("/api/prices").param("node", "HAY2201").param("from", "2026-09-28").param("to", "2026-09-26"))
			.andExpect(status().isBadRequest());
		mvc.perform(get("/api/prices").param("node", "HAY2201").param("from", "2026-01-01").param("to", "2026-09-30"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void runsAndStatus() throws Exception {
		mvc.perform(get("/api/ingest/runs")).andExpect(status().isOk());
		mvc.perform(get("/api/ingest/status")).andExpect(status().isOk()).andExpect(jsonPath("$.running").value(false));
	}

	@Test
	void publishesTheOpenApiDoc() throws Exception {
		mvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.paths['/api/ingest'].post").exists());
	}

}
