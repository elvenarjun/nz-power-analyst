package nz.power.emi.market;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import nz.power.emi.load.DateWindow;

/** Read-only queries over the market tables, for the API. Every query is bounded by a date window. */
@Repository
public class MarketRepository {

	private final JdbcClient jdbc;

	public MarketRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public record NodeSummary(String nodeCode, LocalDate firstDate, LocalDate lastDate, long rows) {
	}

	public record PricePoint(LocalDate tradingDate, int tradingPeriod, Instant periodStartUtc,
			BigDecimal priceNzdMwh) {
	}

	public record DailyPrice(LocalDate tradingDate, BigDecimal avgNzdMwh, BigDecimal minNzdMwh,
			BigDecimal maxNzdMwh, int periods) {
	}

	public record DailyFuelMix(LocalDate tradingDate, String fuelCode, BigDecimal mwh) {
	}

	public record PlantGeneration(String genCode, String siteCode, String fuelCode, String techCode,
			BigDecimal mwh) {
	}

	public List<NodeSummary> nodes() {
		return jdbc.sql("""
				select node_code, min(trading_date) as first_date, max(trading_date) as last_date, count(*) as rows
				from market.final_price
				group by node_code
				order by node_code
				""")
			.query((rs, _) -> new NodeSummary(rs.getString("node_code"), rs.getObject("first_date", LocalDate.class),
					rs.getObject("last_date", LocalDate.class), rs.getLong("rows")))
			.list();
	}

	public List<PricePoint> prices(String node, DateWindow window) {
		return jdbc.sql("""
				select trading_date, trading_period, period_start_utc, price_nzd_mwh
				from market.final_price
				where node_code = ? and trading_date between ? and ?
				order by trading_date, trading_period
				""")
			.params(node, window.from(), window.to())
			.query((rs, _) -> new PricePoint(rs.getObject("trading_date", LocalDate.class), rs.getInt("trading_period"),
					rs.getObject("period_start_utc", OffsetDateTime.class).toInstant(),
					rs.getBigDecimal("price_nzd_mwh")))
			.list();
	}

	public List<DailyPrice> dailyPrices(String node, DateWindow window) {
		return jdbc.sql("""
				select trading_date,
				       round(avg(price_nzd_mwh), 2) as avg_price,
				       min(price_nzd_mwh) as min_price,
				       max(price_nzd_mwh) as max_price,
				       count(*) as periods
				from market.final_price
				where node_code = ? and trading_date between ? and ?
				group by trading_date
				order by trading_date
				""")
			.params(node, window.from(), window.to())
			.query((rs, _) -> new DailyPrice(rs.getObject("trading_date", LocalDate.class),
					rs.getBigDecimal("avg_price"), rs.getBigDecimal("min_price"), rs.getBigDecimal("max_price"),
					rs.getInt("periods")))
			.list();
	}

	/** Generation per day by raw EMI fuel code, in MWh. */
	public List<DailyFuelMix> dailyFuelMix(DateWindow window) {
		return jdbc.sql("""
				select trading_date, fuel_code, round(sum(kwh) / 1000, 1) as mwh
				from market.generation
				where trading_date between ? and ?
				group by trading_date, fuel_code
				order by trading_date, mwh desc
				""")
			.params(window.from(), window.to())
			.query((rs, _) -> new DailyFuelMix(rs.getObject("trading_date", LocalDate.class),
					rs.getString("fuel_code"), rs.getBigDecimal("mwh")))
			.list();
	}

	/** Total generation per plant over the window, largest first, in MWh. */
	public List<PlantGeneration> plants(DateWindow window, int limit) {
		return jdbc.sql("""
				select gen_code, site_code, fuel_code, tech_code, round(sum(kwh) / 1000, 1) as mwh
				from market.generation
				where trading_date between ? and ?
				group by gen_code, site_code, fuel_code, tech_code
				order by mwh desc
				limit ?
				""")
			.params(window.from(), window.to(), limit)
			.query((rs, _) -> new PlantGeneration(rs.getString("gen_code"), rs.getString("site_code"),
					rs.getString("fuel_code"), rs.getString("tech_code"), rs.getBigDecimal("mwh")))
			.list();
	}

}
