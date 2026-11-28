package pl.catalog.dictionary;

import java.util.Locale;
import java.util.regex.Pattern;

/** Dictionary value rules shared by the app and the database. */
public final class DictionaryValues {

	private static final Pattern WHITESPACE = Pattern.compile("\\s+");
	private static final Locale POLISH = Locale.forLanguageTag("pl");

	private DictionaryValues() {
	}

	/** Trims and collapses inner whitespace: the form in which a value is stored. */
	public static String clean(String value) {
		return WHITESPACE.matcher(value.strip()).replaceAll(" ");
	}

	/**
	 * Uniqueness key: same as the generated column
	 * {@code dictionary_entry.normalized_value = lower(regexp_replace(btrim(value), '\s+', ' ', 'g'))}.
	 */
	public static String normalize(String value) {
		return clean(value).toLowerCase(POLISH);
	}
}
