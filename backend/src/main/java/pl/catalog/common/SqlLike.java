package pl.catalog.common;

/** Helpers for LIKE/ILIKE patterns built from user input. */
public final class SqlLike {

	private SqlLike() {
	}

	/** User input is a literal fragment: \, % and _ must not act as wildcards (use with ESCAPE '\'). */
	public static String escape(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	public static String contains(String value) {
		return "%" + escape(value) + "%";
	}
}
