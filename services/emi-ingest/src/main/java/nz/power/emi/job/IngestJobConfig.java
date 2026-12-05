package nz.power.emi.job;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.RunIdIncrementer;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import nz.power.emi.source.Dataset;

/**
 * emiIngestJob: one step per dataset, run in order. Spring Boot launches it at startup.
 *
 * <p>Each step is a tasklet rather than a chunk-oriented reader/processor/writer, because the
 * load is set-based (COPY then one upsert per file). The step itself holds no database
 * transaction: each file gets its own, inside PostgresLoader. Spring Batch still records every
 * job and step execution, with row counts, in the batch schema.
 *
 * <p>The RunIdIncrementer gives each launch a new run.id parameter, so the job can run again
 * with the same settings; idempotency comes from ops.ingest_run and the upserts.
 */
@Configuration
class IngestJobConfig {

	@Bean
	Job emiIngestJob(JobRepository jobRepository, IngestService ingest) {
		return new JobBuilder("emiIngestJob", jobRepository)
			.incrementer(new RunIdIncrementer())
			.start(step("loadFinalPrices", Dataset.FINAL_PRICES, jobRepository, ingest))
			.next(step("loadGeneration", Dataset.GENERATION_MD, jobRepository, ingest))
			.build();
	}

	private static Step step(String name, Dataset dataset, JobRepository jobRepository, IngestService ingest) {
		return new StepBuilder(name, jobRepository).tasklet((contribution, _) -> {
			IngestService.Summary summary = ingest.ingest(dataset);
			contribution.incrementWriteCount(summary.rowsChanged());
			return RepeatStatus.FINISHED;
		}, new ResourcelessTransactionManager()).build();
	}

}
