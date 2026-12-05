package nz.power.emi;

import org.springframework.boot.SpringApplication;

public class TestEmiIngestApplication {

	public static void main(String[] args) {
		SpringApplication.from(EmiIngestApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
