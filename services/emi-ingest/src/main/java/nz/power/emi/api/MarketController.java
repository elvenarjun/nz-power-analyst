package nz.power.emi.api;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import nz.power.emi.market.MarketRepository;
import nz.power.emi.market.MarketRepository.DailyFuelMix;
import nz.power.emi.market.MarketRepository.DailyPrice;
import nz.power.emi.market.MarketRepository.NodeSummary;
import nz.power.emi.market.MarketRepository.PlantGeneration;
import nz.power.emi.market.MarketRepository.PricePoint;

@RestController
@RequestMapping("/api")
@Tag(name = "Market data", description = "View the loaded prices and generation")
class MarketController {

	private final MarketRepository market;

	MarketController(MarketRepository market) {
		this.market = market;
	}

	@GetMapping("/nodes")
	@Operation(summary = "Grid nodes with prices loaded, and the dates covered")
	List<NodeSummary> nodes() {
		return market.nodes();
	}

	@GetMapping("/prices")
	@Operation(summary = "Half-hourly final prices at one node (max 31 days)")
	List<PricePoint> prices(@Parameter(example = "HAY2201") @RequestParam String node,
			@Parameter(example = "2026-09-24") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@Parameter(example = "2026-09-30") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return market.prices(node, Windows.of(from, to, 31));
	}

	@GetMapping("/prices/daily")
	@Operation(summary = "Daily average, min and max price at one node (max 366 days)")
	List<DailyPrice> dailyPrices(@Parameter(example = "HAY2201") @RequestParam String node,
			@Parameter(example = "2026-09-24") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@Parameter(example = "2026-09-30") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return market.dailyPrices(node, Windows.of(from, to, 366));
	}

	@GetMapping("/generation/daily-mix")
	@Operation(summary = "Generation per day by fuel, in MWh (max 366 days)",
			description = "Fuel codes are EMI's raw codes, which vary in spelling (Hydro/HYD, Wind/WIN).")
	List<DailyFuelMix> dailyFuelMix(
			@Parameter(example = "2026-09-24") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@Parameter(example = "2026-09-30") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return market.dailyFuelMix(Windows.of(from, to, 366));
	}

	@GetMapping("/generation/plants")
	@Operation(summary = "Biggest generators over the window, in MWh (max 366 days)")
	List<PlantGeneration> plants(
			@Parameter(example = "2026-09-24") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@Parameter(example = "2026-09-30") @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "20") int limit) {
		return market.plants(Windows.of(from, to, 366), Math.clamp(limit, 1, 500));
	}

}
