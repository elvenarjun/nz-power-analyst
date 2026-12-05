package nz.power.emi.job;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.stereotype.Component;

import nz.power.emi.load.DateWindow;

/**
 * The one way emiIngestJob is started, by the REST API (in the background) and by the batch
 * profile (in the foreground). Only one load runs at a time.
 */
@Component
public class IngestLauncher implements AutoCloseable {

	private static final Logger log = LoggerFactory.getLogger(IngestLauncher.class);

	private final JobOperator jobOperator;

	private final Job emiIngestJob;

	private final AtomicBoolean running = new AtomicBoolean();

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	public IngestLauncher(JobOperator jobOperator, Job emiIngestJob) {
		this.jobOperator = jobOperator;
		this.emiIngestJob = emiIngestJob;
	}

	/** Starts a load and returns at once. @return false when a load is already running */
	public boolean startInBackground(DateWindow window) {
		if (!running.compareAndSet(false, true)) {
			return false;
		}
		executor.submit(() -> {
			try {
				launch(window);
			}
			catch (Exception ex) {
				log.error("emiIngestJob {}..{} could not start", window.from(), window.to(), ex);
			}
			finally {
				running.set(false);
			}
		});
		return true;
	}

	/** Runs a load and waits for it. @return the job's final status */
	public BatchStatus run(DateWindow window) throws Exception {
		if (!running.compareAndSet(false, true)) {
			throw new IllegalStateException("A load is already running");
		}
		try {
			return launch(window);
		}
		finally {
			running.set(false);
		}
	}

	public boolean isRunning() {
		return running.get();
	}

	private BatchStatus launch(DateWindow window) throws Exception {
		JobParameters params = new JobParametersBuilder()
			.addLocalDate(IngestJobConfig.FROM, window.from())
			.addLocalDate(IngestJobConfig.TO, window.to())
			.addLong("requestedAt", System.currentTimeMillis())
			.toJobParameters();
		BatchStatus status = jobOperator.start(emiIngestJob, params).getStatus();
		log.info("emiIngestJob {}..{} finished: {}", window.from(), window.to(), status);
		return status;
	}

	@Override
	public void close() {
		executor.close();
	}

}
