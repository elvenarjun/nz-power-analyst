package nz.power.emi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Two ways to run:
 * <ul>
 * <li>Default: a web app on port 8080 with a REST API and Swagger UI to start loads and view
 * the data. It keeps running.</li>
 * <li>Profile {@code batch}: no web server; runs emiIngestJob once and exits. The exit code is 0
 * when the job completed and non-zero when it failed, so a scheduler (cron, EventBridge) can see
 * failures.</li>
 * </ul>
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class EmiIngestApplication {

	public static void main(String[] args) {
		ConfigurableApplicationContext context = SpringApplication.run(EmiIngestApplication.class, args);
		if (!(context instanceof WebServerApplicationContext)) {
			System.exit(SpringApplication.exit(context));
		}
	}

}
