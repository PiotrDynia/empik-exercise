package pl.catalog.dictionary;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pl.catalog.common.SqlLike;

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

	/** @param created false when an equal value (ignoring case and whitespace) already existed */
	public record AddResult(DictionaryEntry entry, boolean created) {
	}

	/**
	 * Adds a value unless the dictionary already has it in normalized form; returns the entry either way.
	 *
	 * <p>Duplicates are settled by the unique index on (attribute_id, normalized_value), not by a
	 * check-then-insert: {@code ON CONFLICT DO NOTHING} waits for a concurrent insert of the same value
	 * and then skips, so two users adding "Nowa Era" and "nowa  era" at once end up with one row. The
	 * follow-up lookup runs as a new statement (READ COMMITTED), so it sees the row the other one
	 * committed. It normalizes with the same SQL expression as the generated column, so Java and
	 * Postgres can't disagree about what counts as equal.
	 *
	 * @param value already cleaned ({@link DictionaryValues#clean}), which is the form stored
	 */
	public AddResult addIfAbsent(long attributeId, String value) {
		Optional<DictionaryEntry> inserted = jdbc.sql("""
				INSERT INTO dictionary_entry (attribute_id, value) VALUES (:attributeId, :value)
				ON CONFLICT ON CONSTRAINT uq_dictionary_entry_value DO NOTHING
				RETURNING id, attribute_id, value""")
				.param("attributeId", attributeId).param("value", value)
				.query(MAPPER).optional();
		if (inserted.isPresent()) {
			return new AddResult(inserted.get(), true);
		}
		DictionaryEntry existing = jdbc.sql("""
				SELECT id, attribute_id, value FROM dictionary_entry
				WHERE attribute_id = :attributeId
				  AND normalized_value = lower(regexp_replace(btrim(:value), '\\s+', ' ', 'g'))""")
				.param("attributeId", attributeId).param("value", value)
				.query(MAPPER).optional()
				.orElseThrow(() -> new IllegalStateException("Conflict on '" + value + "' but no existing entry"));
		return new AddResult(existing, false);
	}

	/** For the given entry ids, the attribute each belongs to; unknown ids are absent. */
	public Map<Long, Long> attributeIdsOf(Collection<Long> ids) {
		return findByIds(ids).stream().collect(Collectors.toMap(DictionaryEntry::id, DictionaryEntry::attributeId));
	}

	/** Entries by id (unknown ids are skipped), e.g. labels for the values of one product. */
	public List<DictionaryEntry> findByIds(Collection<Long> ids) {
		if (ids.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("SELECT id, attribute_id, value FROM dictionary_entry WHERE id = ANY(?)")
				.param(ids.stream().mapToLong(Long::longValue).toArray())
				.query(MAPPER).list();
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
		String escaped = SqlLike.escape(normalized);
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
}
