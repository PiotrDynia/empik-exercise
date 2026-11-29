package pl.catalog.product;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Write-side access to the product aggregate. The list/search read side uses plain SQL (phase 2). */
public interface ProductRepository extends JpaRepository<Product, Long> {

	/** Loads the product with all its values in one query (no N+1 when building the form). */
	@EntityGraph(attributePaths = "values")
	Optional<Product> findWithValuesById(long id);

	/** A chunk of products with their values in one query (bulk change). */
	@EntityGraph(attributePaths = "values")
	List<Product> findWithValuesByIdIn(Collection<Long> ids);

	Optional<Product> findByEan(String ean);

	boolean existsByEan(String ean);

	boolean existsByEanAndIdNot(String ean, long id);
}
