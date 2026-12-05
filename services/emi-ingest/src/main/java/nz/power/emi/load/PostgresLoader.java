package nz.power.emi.load;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

import javax.sql.DataSource;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.postgresql.PGConnection;
import org.postgresql.copy.PGCopyOutputStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nz.power.emi.source.Dataset;

/**
 * Loads one EMI file into its table, in one transaction:
 * <ol>
 * <li>create the month's partition if it is missing;</li>
 * <li>create a temp staging table shaped like the target (dropped at commit);</li>
 * <li>stream the transformed rows into it with COPY, Postgres's bulk-load path;</li>
 * <li>upsert from staging into the target on the natural key, skipping rows that are unchanged.</li>
 * </ol>
 * A failure anywhere rolls back the whole file, so a month is never half loaded, and
 * loading the same file twice changes nothing the second time.
 */
@Component
public class PostgresLoader {

	private static final DateTimeFormatter PARTITION_SUFFIX = DateTimeFormatter.ofPattern("'y'yyyy'm'MM");

	private final DataSource dataSource;

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	public PostgresLoader(DataSource dataSource, PlatformTransactionManager transactionManager) {
		this.dataSource = dataSource;
		this.jdbc = JdbcClient.create(dataSource);
		this.tx = new TransactionTemplate(transactionManager);
	}

	public record LoadResult(long rowsRead, long rowsChanged) {
	}

	public LoadResult load(Dataset dataset, YearMonth month, Path csv, DateWindow window, String sourceFile) {
		return tx.execute(_ -> {
			ensurePartition(dataset, month);
			jdbc.sql("create temp table stage (like " + dataset.table() + ") on commit drop").update();
			long read = copyIntoStage(dataset, csv, window, sourceFile);
			long changed = jdbc.sql(upsertSql(dataset)).update();
			return new LoadResult(read, changed);
		});
	}

	private void ensurePartition(Dataset dataset, YearMonth month) {
		String partition = dataset.table() + "_" + month.format(PARTITION_SUFFIX);
		jdbc.sql("create table if not exists " + partition + " partition of " + dataset.table()
				+ " for values from ('" + month.atDay(1) + "') to ('" + month.plusMonths(1).atDay(1) + "')")
			.update();
	}

	private long copyIntoStage(Dataset dataset, Path csv, DateWindow window, String sourceFile) {
		// The connection bound to the current transaction, so COPY and the upsert share it.
		Connection connection = DataSourceUtils.getConnection(dataSource);
		String copySql = "copy stage (" + String.join(", ", dataset.columns()) + ") from stdin with (format csv)";
		try (Reader in = Files.newBufferedReader(csv, StandardCharsets.UTF_8);
				CSVPrinter out = new CSVPrinter(new BufferedWriter(new OutputStreamWriter(
						new PGCopyOutputStream(connection.unwrap(PGConnection.class), copySql), StandardCharsets.UTF_8)),
						CSVFormat.POSTGRESQL_CSV)) {
			return dataset.transformer().transform(in, out, window, sourceFile);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("loading " + csv, ex);
		}
		catch (SQLException ex) {
			throw new IllegalStateException("COPY into staging failed for " + csv, ex);
		}
	}

	/**
	 * insert ... select from stage on conflict (key) do update ... where something changed.
	 * The WHERE makes a re-load of identical data a no-op, so the returned count is rows inserted or changed.
	 */
	static String upsertSql(Dataset dataset) {
		List<String> columns = dataset.columns();
		List<String> values = columns.stream().filter(c -> !dataset.keyColumns().contains(c)).toList();
		String cols = String.join(", ", columns);
		return "insert into " + dataset.table() + " as t (" + cols + ")\n"
				+ "select " + cols + " from stage\n"
				+ "on conflict (" + String.join(", ", dataset.keyColumns()) + ") do update set "
				+ values.stream().map(c -> c + " = excluded." + c).collect(Collectors.joining(", ")) + "\n"
				+ "where (" + values.stream().map(c -> "t." + c).collect(Collectors.joining(", "))
				+ ") is distinct from ("
				+ values.stream().map(c -> "excluded." + c).collect(Collectors.joining(", ")) + ")";
	}

}
