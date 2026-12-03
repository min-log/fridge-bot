package com.fridgebot.inventory;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/** 재고가 바뀐 기록 (누가, 언제, 얼마나). 사용·폐기 통계의 원본이다. */
@Entity
@Table(name = "inventory_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InventoryEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long itemId;

	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private InventoryEventType type;

	@Column(nullable = false)
	private BigDecimal quantityDelta;

	@Enumerated(EnumType.STRING)
	private DiscardReason reason;

	/** 영수증 확정으로 담았으면 그 영수증 */
	private Long receiptId;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	InventoryEvent(Long itemId, Long userId, InventoryEventType type, BigDecimal quantityDelta,
			DiscardReason reason) {
		this.itemId = itemId;
		this.userId = userId;
		this.type = type;
		this.quantityDelta = quantityDelta;
		this.reason = reason;
	}

	InventoryEvent fromReceipt(Long receiptId) {
		this.receiptId = receiptId;
		return this;
	}

}
