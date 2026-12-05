package nz.power.emi.config;

import java.net.URI;
import java.nio.file.Path;
import java.time.LocalDate;

import org.springframework.boot.context.properties.ConfigurationProperties;

import nz.power.emi.load.DateWindow;

/**
 * Settings under {@code emi.*} in application.properties.
 *
 * @param from        first NZ trading date to load, inclusive
 * @param to          last NZ trading date to load, inclusive
 * @param baseUrl     EMI website root; dataset paths are appended to it
 * @param downloadDir where downloaded CSVs are kept (gitignored)
 */
@ConfigurationProperties("emi")
public record EmiProperties(LocalDate from, LocalDate to, URI baseUrl, Path downloadDir) {

	public EmiProperties {
		if (from == null || to == null) {
			throw new IllegalArgumentException("emi.from and emi.to must be set (EMI_FROM / EMI_TO)");
		}
		if (to.isBefore(from)) {
			throw new IllegalArgumentException("emi.to (" + to + ") is before emi.from (" + from + ")");
		}
	}

	public DateWindow window() {
		return new DateWindow(from, to);
	}

}
