package pl.catalog.category;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.AbstractIntegrationTest;
import pl.catalog.TestData;
import pl.catalog.attribute.AttributeType;

/** Loading the tree from the real schema. */
@Transactional
class CategoryTreeCacheIT extends AbstractIntegrationTest {

	@Autowired
	CategoryTreeCache cache;

	@Autowired
	JdbcClient jdbc;

	@Test
	void refreshLoadsCategoriesAttributesAndLinksFromDatabase() {
		TestData data = new TestData(jdbc);
		long books = data.category("Książki", null);
		long literature = data.category("Literatura", books);
		long crime = data.category("Kryminał", literature);
		long author = data.attribute("autor", AttributeType.TEXT, true);
		long pages = data.attribute("liczba_stron", AttributeType.NUMBER, false);
		data.link(books, author, true);
		data.link(literature, pages, false);

		CategoryTree tree = cache.refresh();

		assertThat(tree.pathLabel(crime)).isEqualTo("Książki > Literatura > Kryminał");
		assertThat(tree.effectiveAttributes(crime)).extracting(EffectiveAttribute::attributeId)
				.containsExactly(author, pages);
		assertThat(tree.requiredCount(crime)).isEqualTo(1);
		assertThat(tree.attribute(author)).get().extracting(a -> a.multiValued()).isEqualTo(true);
		assertThat(cache.get()).isSameAs(tree);
	}
}
