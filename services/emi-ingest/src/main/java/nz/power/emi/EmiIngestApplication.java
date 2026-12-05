package nz.power.emi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Runs emiIngestJob once and exits. The exit code is 0 when the job completed and
 * non-zero when it failed, so a scheduler (cron, EventBridge) can see failures.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class EmiIngestApplication {

	public static void main(String[] args) {
		System.exit(SpringApplication.exit(SpringApplication.run(EmiIngestApplication.class, args)));
	}

}
