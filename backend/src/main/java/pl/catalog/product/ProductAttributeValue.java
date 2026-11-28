package pl.catalog.product;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

/** One value of one attribute of a product (EAV row). Part of the {@link Product} aggregate. */
@Entity
@Table(name = "product_attribute_value")
public class ProductAttributeValue {

	@Id
	@GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "product_attribute_value_seq")
	@SequenceGenerator(name = "product_attribute_value_seq", sequenceName = "product_attribute_value_seq", allocationSize = 50)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "product_id", nullable = false, updatable = false)
	private Product product;

	@Column(name = "attribute_id", nullable = false, updatable = false)
	private long attributeId;

	@Column(name = "position", nullable = false, updatable = false)
	private short position;

	@Column(name = "value_text", length = 2000)
	private String valueText;

	@Column(name = "value_number", precision = 19, scale = 4)
	private BigDecimal valueNumber;

	@Column(name = "value_bool")
	private Boolean valueBool;

	@Column(name = "dictionary_entry_id")
	private Long dictionaryEntryId;

	protected ProductAttributeValue() {
		// for JPA
	}

	ProductAttributeValue(Product product, long attributeId, int position, AttributeValue value) {
		this.product = product;
		this.attributeId = attributeId;
		this.position = (short) position;
		assign(value);
	}

	/** Sets exactly one value column (DB check ck_pav_exactly_one_value). */
	void assign(AttributeValue value) {
		valueText = null;
		valueNumber = null;
		valueBool = null;
		dictionaryEntryId = null;
		switch (value) {
			case AttributeValue.Text t -> valueText = t.value();
			case AttributeValue.Number n -> valueNumber = n.value();
			case AttributeValue.Bool b -> valueBool = b.value();
			case AttributeValue.DictionaryRef d -> dictionaryEntryId = d.entryId();
		}
	}

	public AttributeValue value() {
		if (valueText != null) return new AttributeValue.Text(valueText);
		if (valueNumber != null) return new AttributeValue.Number(valueNumber);
		if (valueBool != null) return new AttributeValue.Bool(valueBool);
		if (dictionaryEntryId != null) return new AttributeValue.DictionaryRef(dictionaryEntryId);
		throw new IllegalStateException("Attribute value " + id + " has no value set");
	}

	public Long getId() {
		return id;
	}

	public long getAttributeId() {
		return attributeId;
	}

	public int getPosition() {
		return position;
	}
}
