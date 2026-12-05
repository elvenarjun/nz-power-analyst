package nz.power.emi.job;

import java.nio.file.Path;
import java.time.YearMonth;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import nz.power.emi.config.EmiProperties;
import nz.power.emi.load.DateWindow;
import nz.power.emi.load.PostgresLoader;
import nz.power.emi.load.PostgresLoader.LoadResult;
import nz.power.emi.ops.IngestRunRepository;
import nz.power.emi.source.Dataset;
import nz.power.emi.source.EmiClient;
import nz.power.emi.source.EmiFile;
import nz.power.emi.source.RemoteFile;

/**
 * For each monthly file a dataset has inside the configured window:
 * ask EMI for its ETag (HEAD), skip it if that version was already loaded for these dates,
 * otherwise download it, load it, and record the outcome in ops.ingest_run.
 */
@Service
public class IngestService {

	private static final Logger log = LoggerFactory.getLogger(IngestService.class);

	private final EmiProperties properties;

	private final EmiClient emi;

	private final PostgresLoader loader;

	private final IngestRunRepository runs;

	public IngestService(EmiProperties properties, EmiClient emi, PostgresLoader loader, IngestRunRepository runs) {
		this.properties = properties;
		this.emi = emi;
		this.loader = loader;
		this.runs = runs;
	}

	public record Summary(int loaded, int skipped, int missing, long rowsRead, long rowsChanged) {

		Summary plus(LoadResult r) {
			return new Summary(loaded + 1, skipped, missing, rowsRead + r.rowsRead(), rowsChanged + r.rowsChanged());
		}

		Summary skip() {
			return new Summary(loaded, skipped + 1, missing, rowsRead, rowsChanged);
		}

		Summary miss() {
			return new Summary(loaded, skipped, missing + 1, rowsRead, rowsChanged);
		}

	}

	/** Loads the configured window ({@code emi.from} / {@code emi.to}). */
	public Summary ingest(Dataset dataset) {
		return ingest(dataset, properties.window());
	}

	public Summary ingest(Dataset dataset, DateWindow window) {
		Summary summary = new Summary(0, 0, 0, 0, 0);
		for (YearMonth month : window.months()) {
			DateWindow fileWindow = window.within(month);
			EmiFile file = dataset.file(properties.baseUrl(), month);

			Optional<RemoteFile> remote = emi.head(file.url());
			if (remote.isEmpty()) {
				log.warn("{}: not published on EMI yet, skipping", file.fileName());
				summary = summary.miss();
				continue;
			}
			var last = runs.lastSuccess(file.fileName());
			if (last.isPresent() && last.get().isSameVersionAndCovers(remote.get(), fileWindow)) {
				log.info("{}: unchanged (ETag {}) and already loaded for {}..{}, skipping", file.fileName(),
						remote.get().etag(), fileWindow.from(), fileWindow.to());
				summary = summary.skip();
				continue;
			}
			summary = summary.plus(load(file, remote.get(), fileWindow));
		}
		log.info("{}: {}", dataset, summary);
		return summary;
	}

	private LoadResult load(EmiFile file, RemoteFile remote, DateWindow window) {
		long runId = runs.start(file, remote, window);
		try {
			Path target = properties.downloadDir().resolve(file.fileName());
			log.info("{}: downloading {} bytes from {}", file.fileName(), remote.sizeBytes(), file.url());
			emi.download(file.url(), target, remote.sizeBytes());
			LoadResult result = loader.load(file.dataset(), file.month(), target, window, file.fileName());
			runs.succeed(runId, result.rowsRead(), result.rowsChanged());
			log.info("{}: {} rows in {}..{}, {} inserted or changed", file.fileName(), result.rowsRead(),
					window.from(), window.to(), result.rowsChanged());
			return result;
		}
		catch (RuntimeException ex) {
			runs.fail(runId, ex);
			throw ex;
		}
	}

}
