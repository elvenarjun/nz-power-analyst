package nz.power.emi.job;

import org.springframework.batch.core.BatchStatus;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import nz.power.emi.config.EmiProperties;

/**
 * Batch profile only: loads the configured window (emi.from..emi.to) once at startup.
 * The exit code is 0 when the job completed and 1 otherwise, for cron or EventBridge.
 */
@Component
@Profile("batch")
class BatchRunner implements CommandLineRunner, ExitCodeGenerator {

	private final IngestLauncher launcher;

	private final EmiProperties properties;

	private volatile int exitCode = 1;

	BatchRunner(IngestLauncher launcher, EmiProperties properties) {
		this.launcher = launcher;
		this.properties = properties;
	}

	@Override
	public void run(String... args) throws Exception {
		exitCode = launcher.run(properties.window()) == BatchStatus.COMPLETED ? 0 : 1;
	}

	@Override
	public int getExitCode() {
		return exitCode;
	}

}
