package nz.power.emi.api;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import nz.power.emi.config.EmiProperties;
import nz.power.emi.job.IngestLauncher;
import nz.power.emi.load.DateWindow;
import nz.power.emi.ops.IngestRunRepository;
import nz.power.emi.ops.IngestRunView;

@RestController
@RequestMapping("/api/ingest")
@Tag(name = "Ingest", description = "Start EMI loads and see how they went")
class IngestController {

	private final IngestLauncher launcher;

	private final IngestRunRepository runs;

	private final EmiProperties properties;

	IngestController(IngestLauncher launcher, IngestRunRepository runs, EmiProperties properties) {
		this.launcher = launcher;
		this.runs = runs;
		this.properties = properties;
	}

	record IngestStarted(LocalDate from, LocalDate to, String message) {
	}

	record IngestStatus(boolean running, LocalDate defaultFrom, LocalDate defaultTo) {
	}

	@PostMapping
	@Operation(summary = "Start a load in the background",
			description = "Loads final prices and generation for the window (NZ trading dates, inclusive). "
					+ "Files already loaded with the same ETag are skipped. Returns 202 straight away; "
					+ "follow progress with GET /api/ingest/runs. Returns 409 if a load is already running.")
	ResponseEntity<IngestStarted> start(
			@Parameter(description = "First trading date; defaults to EMI_FROM", example = "2026-09-24")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@Parameter(description = "Last trading date; defaults to EMI_TO", example = "2026-09-30")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		DateWindow window = Windows.of(from == null ? properties.from() : from, to == null ? properties.to() : to,
				Windows.MAX_INGEST_DAYS);
		if (!launcher.startInBackground(window)) {
			return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new IngestStarted(window.from(), window.to(), "A load is already running; try again later"));
		}
		return ResponseEntity.accepted()
			.body(new IngestStarted(window.from(), window.to(), "Started; see GET /api/ingest/runs"));
	}

	@GetMapping("/status")
	@Operation(summary = "Is a load running now, and what window is the default")
	IngestStatus status() {
		return new IngestStatus(launcher.isRunning(), properties.from(), properties.to());
	}

	@GetMapping("/runs")
	@Operation(summary = "Recent file loads from ops.ingest_run, newest first")
	List<IngestRunView> runs(@RequestParam(defaultValue = "20") int limit) {
		return runs.recent(Math.clamp(limit, 1, 500));
	}

}
