package nz.power.emi.ops;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import nz.power.emi.load.DateWindow;
import nz.power.emi.source.EmiFile;
import nz.power.emi.source.RemoteFile;

/**
 * Reads and writes ops.ingest_run. Each call runs in its own short transaction (auto-commit),
 * outside the file's load transaction, so a FAILED row survives the rollback of the load.
 */
@Repository
public class IngestRunRepository {

	private final JdbcClient jdbc;

	public IngestRunRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** The last successful load of a file: which version (ETag) and which dates it covered. */
	public record LastSuccess(String etag, DateWindow window) {

		public boolean isSameVersionAndCovers(RemoteFile remote, DateWindow wanted) {
			return Objects.equals(etag, remote.etag()) && window.covers(wanted);
		}

	}

	public Optional<LastSuccess> lastSuccess(String fileName) {
		return jdbc.sql("""
				select etag, window_from, window_to from ops.ingest_run
				where file_name = ? and status = 'SUCCESS'
				order by finished_at desc limit 1
				""")
			.param(fileName)
			.query((rs, _) -> new LastSuccess(rs.getString("etag"),
					new DateWindow(rs.getObject("window_from", LocalDate.class), rs.getObject("window_to", LocalDate.class))))
			.optional();
	}

	public long start(EmiFile file, RemoteFile remote, DateWindow window) {
		return jdbc.sql("""
				insert into ops.ingest_run
				  (dataset, file_name, source_url, etag, size_bytes, last_modified, window_from, window_to, status)
				values (?, ?, ?, ?, ?, ?, ?, ?, 'RUNNING')
				returning id
				""")
			.params(file.dataset().name(), file.fileName(), file.url().toString(), remote.etag(), remote.sizeBytes(),
					remote.lastModified() == null ? null : Timestamp.from(remote.lastModified()), window.from(),
					window.to())
			.query(Long.class)
			.single();
	}

	public void succeed(long id, long rowsRead, long rowsChanged) {
		jdbc.sql("""
				update ops.ingest_run
				set status = 'SUCCESS', rows_read = ?, rows_changed = ?, finished_at = now()
				where id = ?
				""").params(rowsRead, rowsChanged, id).update();
	}

	public void fail(long id, Exception error) {
		jdbc.sql("update ops.ingest_run set status = 'FAILED', error = ?, finished_at = now() where id = ?")
			.params(String.valueOf(error), id)
			.update();
	}

}
