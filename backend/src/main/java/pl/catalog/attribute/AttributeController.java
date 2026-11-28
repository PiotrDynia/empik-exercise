package pl.catalog.attribute;

import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pl.catalog.category.CategoryTreeCache;

/** Attribute definitions, e.g. for the "filter by dictionary attribute" and bulk-change pickers. */
@RestController
@RequestMapping("/api/attributes")
class AttributeController {

	private static final Collator POLISH = Collator.getInstance(Locale.forLanguageTag("pl"));

	private final CategoryTreeCache cache;

	AttributeController(CategoryTreeCache cache) {
		this.cache = cache;
	}

	record AttributeResponse(long id, String code, String name, AttributeType type, boolean multiValued) {
	}

	/** All attributes (~300), optionally of one type, sorted by name. */
	@GetMapping
	List<AttributeResponse> list(@RequestParam(required = false) AttributeType type) {
		return cache.get().attributes().stream()
				.filter(a -> type == null || a.type() == type)
				.sorted(Comparator.comparing(Attribute::name, POLISH))
				.map(a -> new AttributeResponse(a.id(), a.code(), a.name(), a.type(), a.multiValued()))
				.toList();
	}
}
