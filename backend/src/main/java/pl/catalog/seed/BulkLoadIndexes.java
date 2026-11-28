package pl.catalog.seed;

import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Temporarily removes secondary indexes, unique and foreign-key constraints of tables that are
 * about to be bulk-loaded, and recreates them afterwards.
 *
 * <p>During COPY every row would otherwise update each index and fire a trigger per foreign key
 * (one lookup in the referenced table per row). Building an index once over the loaded data
 * (a sort) and validating a foreign key once (a single join) is several times faster.
 *
 * <p>The definitions are read from the catalog ({@code pg_get_constraintdef},
 * {@code pg_get_indexdef}), so the Flyway migration stays the only place they are written down.
 * Primary keys and CHECK constraints stay: they are cheap per row, and primary keys are referenced
 * by other tables. Everything runs in the caller's transaction (PostgreSQL DDL is transactional),
 * so a failure rolls the whole thing back.
 */
final class BulkLoadIndexes {

	private record Constraint(String table, String name, String definition, boolean foreignKey) {
	}

	private record Index(String name, String definition) {
	}

	private final JdbcClient jdbc;
	private final List<Constraint> constraints = new ArrayList<>();
	private final List<Index> indexes = new ArrayList<>();

	private BulkLoadIndexes(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	static BulkLoadIndexes suspend(JdbcClient jdbc, String... tables) {
		BulkLoadIndexes suspended = new BulkLoadIndexes(jdbc);
		for (String table : tables) {
			suspended.suspendTable(table);
		}
		return suspended;
	}

	private void suspendTable(String table) {
		List<Constraint> tableConstraints = jdbc.sql("""
				SELECT conname, pg_get_constraintdef(oid) AS def, contype = 'f' AS fk
				FROM pg_constraint
				WHERE conrelid = ?::regclass AND contype IN ('u', 'f')
				ORDER BY conname""")
				.param(table)
				.query((rs, n) -> new Constraint(table, rs.getString("conname"), rs.getString("def"), rs.getBoolean("fk")))
				.list();

		// Plain indexes only; indexes backing a constraint (PK, unique) go with the constraint.
		List<Index> tableIndexes = jdbc.sql("""
				SELECT i.indexrelid::regclass::text AS name, pg_get_indexdef(i.indexrelid) AS def
				FROM pg_index i
				WHERE i.indrelid = ?::regclass
				  AND NOT EXISTS (SELECT 1 FROM pg_constraint c WHERE c.conindid = i.indexrelid)
				ORDER BY 1""")
				.param(table)
				.query((rs, n) -> new Index(rs.getString("name"), rs.getString("def")))
				.list();

		for (Constraint c : tableConstraints) {
			jdbc.sql("ALTER TABLE " + table + " DROP CONSTRAINT " + c.name()).update();
		}
		for (Index index : tableIndexes) {
			jdbc.sql("DROP INDEX " + index.name()).update();
		}
		constraints.addAll(tableConstraints);
		indexes.addAll(tableIndexes);
	}

	/** Recreates indexes and unique constraints first, then validates foreign keys. */
	void restore() {
		for (Index index : indexes) {
			jdbc.sql(index.definition()).update();
		}
		for (Constraint c : constraints) {
			if (!c.foreignKey()) {
				addConstraint(c);
			}
		}
		for (Constraint c : constraints) {
			if (c.foreignKey()) {
				addConstraint(c);
			}
		}
	}

	private void addConstraint(Constraint c) {
		jdbc.sql("ALTER TABLE " + c.table() + " ADD CONSTRAINT " + c.name() + " " + c.definition()).update();
	}
}
