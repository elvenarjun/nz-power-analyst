package nz.power.emi;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** The app starts and Flyway migrates a fresh database. The job itself is not launched. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.batch.job.enabled=false")
class EmiIngestApplicationTests {

	@Test
	void contextLoads() {
	}

}
