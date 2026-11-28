package pl.catalog.product;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Product aggregate root: the product and its attribute values.
 *
 * <p>The category is referenced by id, not as an entity: categories live outside the aggregate
 * (read-only, served from the in-memory CategoryTree).
 *
 * <p>Every mutation goes through a method that also bumps {@code updatedAt}. That keeps the
 * root dirty even when only values change, so Hibernate increments {@code version} (optimistic
 * locking): changes to the inverse-side {@code values} collection alone would not do that.
 */
@Entity
@Table(name = "product")
public class Product {

	@Id
	@GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "product_seq")
	@SequenceGenerator(name = "product_seq", sequenceName = "product_seq", allocationSize = 50)
	private Long id;

	@Column(nullable = false, length = 13)
	private String ean;

	@Column(nullable = false, length = 300)
	private String name;

	@Column(name = "category_id", nullable = false)
	private long categoryId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private ProductStatus status;

	@Column(name = "required_total", nullable = false)
	private short requiredTotal;

	@Column(name = "required_filled", nullable = false)
	private short requiredFilled;

	@Version
	private long version;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("attributeId ASC, position ASC")
	private List<ProductAttributeValue> values = new ArrayList<>();

	protected Product() {
		// for JPA
	}

	public Product(String ean, String name, long categoryId, Instant now) {
		this.ean = Objects.requireNonNull(ean);
		this.name = Objects.requireNonNull(name);
		this.categoryId = categoryId;
		this.status = ProductStatus.DRAFT;
		this.createdAt = now;
		this.updatedAt = now;
	}

	public void rename(String name, Instant now) {
		this.name = Objects.requireNonNull(name);
		touch(now);
	}

	public void changeEan(String ean, Instant now) {
		this.ean = Objects.requireNonNull(ean);
		touch(now);
	}

	public void moveToCategory(long categoryId, Instant now) {
		this.categoryId = categoryId;
		touch(now);
	}

	/**
	 * Replaces all values of one attribute. Existing rows are updated in place by position, and
	 * only the surplus is deleted or the shortfall inserted. This matters because Hibernate
	 * flushes inserts before deletes: "delete all, insert new" would hit the unique constraint
	 * on (product_id, attribute_id, position).
	 */
	public void replaceValues(long attributeId, List<? extends AttributeValue> newValues, Instant now) {
		List<ProductAttributeValue> existing = values.stream()
				.filter(v -> v.getAttributeId() == attributeId)
				.sorted(Comparator.comparingInt(ProductAttributeValue::getPosition))
				.toList();

		for (int i = 0; i < newValues.size(); i++) {
			if (i < existing.size()) {
				existing.get(i).assign(newValues.get(i));
			} else {
				values.add(new ProductAttributeValue(this, attributeId, i, newValues.get(i)));
			}
		}
		if (existing.size() > newValues.size()) {
			values.removeAll(existing.subList(newValues.size(), existing.size()));
		}
		touch(now);
	}

	/** Removes values of attributes not in {@code keepAttributeIds} (e.g. after a category change). */
	public void retainValuesOf(Set<Long> keepAttributeIds, Instant now) {
		if (values.removeIf(v -> !keepAttributeIds.contains(v.getAttributeId()))) {
			touch(now);
		}
	}

	/**
	 * Records completeness and status together, so the invariant "ACTIVE ⇒ complete" can never be
	 * broken through this aggregate. The database enforces the same rule (ck_product_active_complete).
	 */
	public void applyCompletenessAndStatus(int requiredTotal, int requiredFilled, ProductStatus status, Instant now) {
		if (requiredFilled < 0 || requiredFilled > requiredTotal) {
			throw new IllegalArgumentException("Invalid completeness " + requiredFilled + "/" + requiredTotal);
		}
		if (status == ProductStatus.ACTIVE && requiredFilled != requiredTotal) {
			throw new IllegalStateException("Product " + id + " cannot be ACTIVE: only "
					+ requiredFilled + "/" + requiredTotal + " required attributes filled");
		}
		this.requiredTotal = (short) requiredTotal;
		this.requiredFilled = (short) requiredFilled;
		this.status = status;
		touch(now);
	}

	private void touch(Instant now) {
		this.updatedAt = now;
	}

	/** Values grouped by attribute id, each list ordered by position. */
	public Map<Long, List<AttributeValue>> valuesByAttribute() {
		return values.stream()
				.sorted(Comparator.comparingLong(ProductAttributeValue::getAttributeId)
						.thenComparingInt(ProductAttributeValue::getPosition))
				.collect(Collectors.groupingBy(ProductAttributeValue::getAttributeId,
						LinkedHashMap::new,
						Collectors.mapping(ProductAttributeValue::value, Collectors.toList())));
	}

	public List<ProductAttributeValue> getValues() {
		return Collections.unmodifiableList(values);
	}

	public Long getId() {
		return id;
	}

	public String getEan() {
		return ean;
	}

	public String getName() {
		return name;
	}

	public long getCategoryId() {
		return categoryId;
	}

	public ProductStatus getStatus() {
		return status;
	}

	public int getRequiredTotal() {
		return requiredTotal;
	}

	public int getRequiredFilled() {
		return requiredFilled;
	}

	public long getVersion() {
		return version;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
