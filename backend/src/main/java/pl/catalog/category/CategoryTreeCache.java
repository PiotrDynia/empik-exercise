package pl.catalog.category;

import org.springframework.stereotype.Component;

/**
 * Holds the current {@link CategoryTree}. Loaded lazily on first use, so that the data seeder
 * (which runs after startup) can fill the database first and then call {@link #refresh()}.
 * The tree is immutable, so readers never need locking; a refresh swaps the reference.
 */
@Component
public class CategoryTreeCache {

	private final CategoryTreeLoader loader;
	private volatile CategoryTree tree;

	CategoryTreeCache(CategoryTreeLoader loader) {
		this.loader = loader;
	}

	public CategoryTree get() {
		CategoryTree current = tree;
		if (current == null) {
			synchronized (this) {
				current = tree;
				if (current == null) {
					current = loader.load();
					tree = current;
				}
			}
		}
		return current;
	}

	/** Reloads from the database; call after the category structure changed (e.g. seeding). */
	public CategoryTree refresh() {
		CategoryTree fresh = loader.load();
		tree = fresh;
		return fresh;
	}
}
