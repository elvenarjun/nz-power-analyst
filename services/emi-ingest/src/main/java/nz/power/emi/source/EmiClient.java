package nz.power.emi.source;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Talks to EMI over HTTPS. EMI links redirect to Azure Blob Storage, so redirects are followed. */
@Component
public class EmiClient {

	private static final Logger log = LoggerFactory.getLogger(EmiClient.class);

	private static final String USER_AGENT = "emi-ingest/0.1";

	private static final int ATTEMPTS = 3;

	private final HttpClient http = HttpClient.newBuilder()
		.followRedirects(HttpClient.Redirect.NORMAL)
		.connectTimeout(Duration.ofSeconds(20))
		.build();

	/** HEAD request: file metadata, or empty if the file is not published (404). */
	public Optional<RemoteFile> head(URI url) {
		HttpRequest request = request(url).method("HEAD", HttpRequest.BodyPublishers.noBody()).build();
		HttpResponse<Void> response = send(request, HttpResponse.BodyHandlers.discarding());
		if (response.statusCode() == 404) {
			return Optional.empty();
		}
		requireOk(response, url);
		var headers = response.headers();
		String etag = headers.firstValue("ETag").orElse(null);
		long size = headers.firstValueAsLong("Content-Length").orElse(-1);
		Instant lastModified = headers.firstValue("Last-Modified")
			.map(v -> ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
			.orElse(null);
		return Optional.of(new RemoteFile(etag, size, lastModified));
	}

	/**
	 * Downloads to {@code target}, via a .part file so a broken download never looks complete.
	 * Checks the byte count against the size HEAD reported.
	 */
	public Path download(URI url, Path target, long expectedSize) {
		HttpRequest request = request(url).GET().build();
		Path part = target.resolveSibling(target.getFileName() + ".part");
		try {
			Files.createDirectories(target.getParent());
			HttpResponse<Path> response = send(request, HttpResponse.BodyHandlers.ofFile(part));
			requireOk(response, url);
			long actual = Files.size(part);
			if (expectedSize >= 0 && actual != expectedSize) {
				throw new IOException("downloaded " + actual + " bytes from " + url + ", expected " + expectedSize);
			}
			return Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private HttpRequest.Builder request(URI url) {
		return HttpRequest.newBuilder(url).timeout(Duration.ofMinutes(5)).header("User-Agent", USER_AGENT);
	}

	/** Retries network errors and 5xx responses with a growing pause; anything else fails at once. */
	private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
		for (int attempt = 1;; attempt++) {
			try {
				HttpResponse<T> response = http.send(request, handler);
				if (response.statusCode() < 500 || attempt == ATTEMPTS) {
					return response;
				}
				log.warn("{} {} returned {}, retrying", request.method(), request.uri(), response.statusCode());
			}
			catch (IOException ex) {
				if (attempt == ATTEMPTS) {
					throw new UncheckedIOException(ex);
				}
				log.warn("{} {} failed ({}), retrying", request.method(), request.uri(), ex.toString());
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("interrupted", ex);
			}
			sleep(Duration.ofSeconds(2L * attempt));
		}
	}

	private static void requireOk(HttpResponse<?> response, URI url) {
		if (response.statusCode() / 100 != 2) {
			throw new IllegalStateException("GET/HEAD " + url + " returned HTTP " + response.statusCode());
		}
	}

	private static void sleep(Duration pause) {
		try {
			Thread.sleep(pause);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("interrupted", ex);
		}
	}

}
