package nz.power.emi.job;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import nz.power.emi.config.EmiProperties;
import nz.power.emi.load.DateWindow;
import nz.power.emi.source.Dataset;

/**
 * emiIngestJob: one step per dataset, run in order. Spring Boot launches it at startup.
 *
 * <p>Each step is a tasklet rather than a chunk-oriented reader/processor/writer, because the
 * load is set-based (COPY then one upsert per file). The step itself holds no database
 * transaction: each file gets its own, inside PostgresLoader. Spring Batch still records every
 * job and step execution, with row counts, in the batch schema.
 *
 * <p>IngestLauncher starts it with job parameters {@code from}, {@code to} and a unique
 * {@code requestedAt}, so the same window can be loaded again; idempotency comes from
 * ops.ingest_run and the upserts. There is deliberately no incrementer: with one, Spring Batch
 * ignores the parameters passed in.
 */
@Configuration
class IngestJobConfig {

	static final String JOB_NAME = "emiIngestJob";

	static final String FROM = "from";

	static final String TO = "to";

	@Bean
	Job emiIngestJob(JobRepository jobRepository, IngestService ingest, EmiProperties properties) {
		return new JobBuilder(JOB_NAME, jobRepository)
			.start(step("loadFinalPrices", Dataset.FINAL_PRICES, jobRepository, ingest, properties))
			.next(step("loadGeneration", Dataset.GENERATION_MD, jobRepository, ingest, properties))
			.build();
	}

	private static Step step(String name, Dataset dataset, JobRepository jobRepository, IngestService ingest,
			EmiProperties properties) {
		return new StepBuilder(name, jobRepository).tasklet((contribution, _) -> {
			var params = contribution.getStepExecution().getJobExecution().getJobParameters();
			DateWindow window = new DateWindow(params.getLocalDate(FROM, properties.from()),
					params.getLocalDate(TO, properties.to()));
			IngestService.Summary summary = ingest.ingest(dataset, window);
			contribution.incrementWriteCount(summary.rowsChanged());
			return RepeatStatus.FINISHED;
		}, new ResourcelessTransactionManager()).build();
	}

}
