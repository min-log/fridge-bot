package com.fridgebot.receipt;

import java.math.BigDecimal;

import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "receipt_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReceiptItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "receipt_id")
	private Receipt receipt;

	private int lineNo;

	@Column(nullable = false)
	private String rawName;

	@Column(nullable = false)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ItemCategory category;

	@Column(nullable = false)
	private BigDecimal quantity;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private QuantityUnit unit;

	private BigDecimal unitPrice;

	@Column(nullable = false)
	private BigDecimal amount;

	private boolean excluded;

	ReceiptItem(Receipt receipt, int lineNo, ReceiptLine line) {
		this.receipt = receipt;
		this.lineNo = lineNo;
		this.rawName = line.rawName();
		this.name = line.name();
		this.category = line.category();
		this.quantity = line.quantity();
		this.unit = line.unit();
		this.unitPrice = line.unitPrice();
		this.amount = line.amount();
		this.excluded = line.excluded();
	}

}
