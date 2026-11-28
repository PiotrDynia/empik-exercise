package pl.catalog.dictionary;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class DictionaryRepository {

	private static final RowMapper<DictionaryEntry> MAPPER = (rs, n) ->
			new DictionaryEntry(rs.getLong("id"), rs.getLong("attribute_id"), rs.getString("value"));

	private final JdbcClient jdbc;

	DictionaryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public Optional<DictionaryEntry> findById(long id) {
		return jdbc.sql("SELECT id, attribute_id, value FROM dictionary_entry WHERE id = ?")
				.param(id).query(MAPPER).optional();
	}

	/**
	 * Searches one attribute's dictionary by a fragment of the value, ignoring case and extra
	 * whitespace. Ranking: values starting with the query, then values with a word starting with it
	 * ("znak" finds "Wydawnictwo Znak"), then any other match; alphabetically within each group.
	 *
	 * <p>The {@code LIKE '%...%'} filter is served by the trigram index on normalized_value for
	 * queries of 3+ characters; shorter queries scan the attribute's entries (at most 50k rows).
	 * An empty query lists the first entries alphabetically via the (attribute_id, normalized_value)
	 * unique index.
	 */
	public List<DictionaryEntry> search(long attributeId, String query, int limit) {
		String normalized = DictionaryValues.normalize(query);
		if (normalized.isEmpty()) {
			return jdbc.sql("""
					SELECT id, attribute_id, value FROM dictionary_entry
					WHERE attribute_id = :attributeId
					ORDER BY normalized_value, id
					LIMIT :limit""")
					.param("attributeId", attributeId).param("limit", limit)
					.query(MAPPER).list();
		}
		String escaped = escapeLike(normalized);
		return jdbc.sql("""
				SELECT id, attribute_id, value FROM dictionary_entry
				WHERE attribute_id = :attributeId AND normalized_value LIKE :contains ESCAPE '\\'
				ORDER BY CASE WHEN normalized_value LIKE :prefix ESCAPE '\\' THEN 0
				              WHEN normalized_value LIKE :wordPrefix ESCAPE '\\' THEN 1
				              ELSE 2 END,
				         normalized_value, id
				LIMIT :limit""")
				.param("attributeId", attributeId)
				.param("contains", "%" + escaped + "%")
				.param("prefix", escaped + "%")
				.param("wordPrefix", "% " + escaped + "%")
				.param("limit", limit)
				.query(MAPPER).list();
	}

	/** User input is a literal fragment: % and _ must not act as wildcards. */
	static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}
}
