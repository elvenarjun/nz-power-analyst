package nz.power.emi.ops;

import java.time.Instant;
import java.time.LocalDate;

/** One row of ops.ingest_run, as shown by the API. */
public record IngestRunView(long id, String dataset, String fileName, String status, LocalDate windowFrom,
		LocalDate windowTo, Long rowsRead, Long rowsChanged, String etag, Instant startedAt, Instant finishedAt,
		String error) {
}
