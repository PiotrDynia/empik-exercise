package pl.catalog.dictionary;

import java.net.URI;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pl.catalog.attribute.Attribute;
import pl.catalog.attribute.AttributeType;
import pl.catalog.category.CategoryTreeCache;
import pl.catalog.common.BadRequestException;
import pl.catalog.common.FieldViolation;
import pl.catalog.common.NotFoundException;
import pl.catalog.common.ValidationException;

/**
 * Dictionary values. Dictionaries can be large (50k publishers), so the client never downloads one
 * whole: it searches (autocomplete) and fetches single entries by id.
 */
@RestController
@RequestMapping("/api")
class DictionaryController {

	/** dictionary_entry.value is varchar(300). */
	static final int VALUE_MAX = 300;

	private final DictionaryRepository dictionaries;
	private final CategoryTreeCache cache;

	DictionaryController(DictionaryRepository dictionaries, CategoryTreeCache cache) {
		this.dictionaries = dictionaries;
		this.cache = cache;
	}

	record DictionaryEntryResponse(long id, long attributeId, String value) {
		static DictionaryEntryResponse of(DictionaryEntry e) {
			return new DictionaryEntryResponse(e.id(), e.attributeId(), e.value());
		}
	}

	record AddDictionaryEntryRequest(String value) {
	}

	record DictionarySearchResponse(List<DictionaryEntryResponse> items, boolean hasMore) {
	}

	@GetMapping("/attributes/{attributeId}/dictionary-entries")
	DictionarySearchResponse search(@PathVariable long attributeId,
			@RequestParam(defaultValue = "") @Size(max = 100) String q,
			@RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {

		requireDictionaryAttribute(attributeId);
		// One extra row tells whether there are more matches than shown ("type more to narrow down").
		List<DictionaryEntry> found = dictionaries.search(attributeId, q, limit + 1);
		boolean hasMore = found.size() > limit;
		List<DictionaryEntryResponse> items = found.stream().limit(limit).map(DictionaryEntryResponse::of).toList();
		return new DictionarySearchResponse(items, hasMore);
	}

	/** Label lookup, e.g. for a dictionary filter restored from the URL. */
	@GetMapping("/dictionary-entries/{id}")
	DictionaryEntryResponse get(@PathVariable long id) {
		return dictionaries.findById(id).map(DictionaryEntryResponse::of)
				.orElseThrow(() -> new NotFoundException("Dictionary entry", id));
	}

	/**
	 * Adds a value to an attribute's dictionary (inline, from the product form). Idempotent with respect
	 * to case and whitespace: 201 with the new entry, or 200 with the existing one when "Znak" is added
	 * as " ZNAK ". The UI selects the returned entry in both cases.
	 */
	@PostMapping("/attributes/{attributeId}/dictionary-entries")
	ResponseEntity<DictionaryEntryResponse> add(@PathVariable long attributeId,
			@RequestBody AddDictionaryEntryRequest request) {
		requireDictionaryAttribute(attributeId);
		String value = request.value() == null ? "" : DictionaryValues.clean(request.value());
		if (value.isEmpty()) {
			throw new ValidationException(List.of(new FieldViolation("value", "REQUIRED", "Value is required")));
		}
		if (value.length() > VALUE_MAX) {
			throw new ValidationException(List.of(new FieldViolation("value", "TOO_LONG",
					"Value is longer than " + VALUE_MAX + " characters")));
		}
		DictionaryRepository.AddResult result = dictionaries.addIfAbsent(attributeId, value);
		DictionaryEntryResponse body = DictionaryEntryResponse.of(result.entry());
		return result.created()
				? ResponseEntity.created(URI.create("/api/dictionary-entries/" + body.id())).body(body)
				: ResponseEntity.ok(body);
	}

	private void requireDictionaryAttribute(long attributeId) {
		Attribute attribute = cache.get().attribute(attributeId)
				.orElseThrow(() -> new NotFoundException("Attribute", attributeId));
		if (attribute.type() != AttributeType.DICTIONARY) {
			throw new BadRequestException("NOT_A_DICTIONARY_ATTRIBUTE",
					"Attribute " + attributeId + " is " + attribute.type() + ", not DICTIONARY");
		}
	}
}
