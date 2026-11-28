package pl.catalog.seed;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;

import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;

/**
 * Streams rows into PostgreSQL with {@code COPY ... FROM STDIN} (text format), buffering about
 * 1 MB at a time. COPY is far faster than batched INSERTs for millions of rows: one statement,
 * no per-row parse/plan, minimal protocol overhead.
 */
final class PgCopyWriter {

	private static final int FLUSH_THRESHOLD = 1 << 20;

	private final CopyIn copyIn;
	private final StringBuilder buffer = new StringBuilder(FLUSH_THRESHOLD + 4096);

	private PgCopyWriter(CopyIn copyIn) {
		this.copyIn = copyIn;
	}

	/** {@code tableAndColumns} e.g. {@code "product (id, ean, name)"}. */
	static PgCopyWriter open(Connection connection, String tableAndColumns) throws SQLException {
		CopyIn copyIn = connection.unwrap(PGConnection.class).getCopyAPI()
				.copyIn("COPY " + tableAndColumns + " FROM STDIN (FORMAT text)");
		return new PgCopyWriter(copyIn);
	}

	/** Writes one row; {@code null} becomes SQL NULL, everything else its {@code toString()}. */
	void row(Object... columns) throws SQLException {
		for (int i = 0; i < columns.length; i++) {
			if (i > 0) {
				buffer.append('\t');
			}
			Object value = columns[i];
			if (value == null) {
				buffer.append("\\N");
			} else {
				appendEscaped(value.toString());
			}
		}
		buffer.append('\n');
		if (buffer.length() >= FLUSH_THRESHOLD) {
			flush();
		}
	}

	/** Finishes the COPY and returns the number of rows the server accepted. */
	long finish() throws SQLException {
		flush();
		return copyIn.endCopy();
	}

	private void flush() throws SQLException {
		if (buffer.isEmpty()) {
			return;
		}
		byte[] bytes = buffer.toString().getBytes(StandardCharsets.UTF_8);
		copyIn.writeToCopy(bytes, 0, bytes.length);
		buffer.setLength(0);
	}

	private void appendEscaped(String value) {
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			switch (c) {
				case '\\' -> buffer.append("\\\\");
				case '\t' -> buffer.append("\\t");
				case '\n' -> buffer.append("\\n");
				case '\r' -> buffer.append("\\r");
				default -> buffer.append(c);
			}
		}
	}
}
