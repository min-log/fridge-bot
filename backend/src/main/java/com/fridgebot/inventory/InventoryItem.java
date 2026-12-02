package com.fridgebot.inventory;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

import com.fridgebot.common.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 냉장고 안의 재료 하나. 사용·폐기·수정·삭제 규칙과 상태 전이를 여기에 모은다.
 * 변경 메서드는 저장할 {@link InventoryEvent}를 돌려주고, 저장은 서비스가 한다.
 */
@Entity
@Table(name = "inventory_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InventoryItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long householdId;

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

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private StorageLocation location;

	@Column(nullable = false)
	private LocalDate purchasedOn;

	@Column(nullable = false)
	private LocalDate expiresOn;

	@Column(nullable = false)
	private boolean expiresOnEstimated;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ItemStatus status;

	/** 낙관적 락. 요청의 version이 다르면 다른 기기·구성원이 먼저 바꾼 것이다. */
	@Version
	private Long version;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;

	/**
	 * @param expiresOn 사용자가 입력한 유통기한. null이면 estimatedExpiresOn을 쓴다
	 */
	public InventoryItem(Long householdId, String name, ItemCategory category, BigDecimal quantity,
			QuantityUnit unit, StorageLocation location, LocalDate purchasedOn, LocalDate expiresOn,
			LocalDate estimatedExpiresOn) {
		requirePositive(quantity);
		this.householdId = householdId;
		this.name = name;
		this.category = category;
		this.quantity = quantity;
		this.unit = unit;
		this.location = location;
		this.purchasedOn = purchasedOn;
		this.expiresOnEstimated = expiresOn == null;
		this.expiresOn = expiresOn != null ? expiresOn : estimatedExpiresOn;
		this.status = ItemStatus.ACTIVE;
	}

	public InventoryEvent added(Long userId) {
		return new InventoryEvent(id, userId, InventoryEventType.ADD, quantity, null);
	}

	/**
	 * 같은 재료를 같은 유통기한으로 또 담으면 새 줄을 만들지 않고 양을 늘린다.
	 * 이번에 날짜를 직접 정해 담았으면 그 날짜가 확인된 것으로 보고 추정 표시를 뗀다.
	 */
	public InventoryEvent addMore(Long userId, BigDecimal amount, boolean expiresOnEntered) {
		requireActive();
		requirePositive(amount);
		quantity = quantity.add(amount);
		if (expiresOnEntered) {
			expiresOnEstimated = false;
		}
		return new InventoryEvent(id, userId, InventoryEventType.ADD, amount, null);
	}

	/** 일부 또는 전부 사용. 남은 양이 0이 되면 다 먹은 상태가 된다. */
	public InventoryEvent consume(Long userId, BigDecimal amount) {
		requireActive();
		requirePositive(amount);
		if (amount.compareTo(quantity) > 0) {
			throw ApiException.badRequest("INSUFFICIENT_QUANTITY", "남은 양보다 많이 사용할 수 없습니다.");
		}
		quantity = quantity.subtract(amount);
		if (quantity.signum() == 0) {
			status = ItemStatus.CONSUMED;
		}
		return new InventoryEvent(id, userId, InventoryEventType.CONSUME, amount.negate(), null);
	}

	/** 남은 양 전부를 버린다. */
	public InventoryEvent discard(Long userId, DiscardReason reason) {
		requireActive();
		Objects.requireNonNull(reason, "reason");
		BigDecimal discarded = quantity;
		quantity = BigDecimal.ZERO;
		status = ItemStatus.DISCARDED;
		return new InventoryEvent(id, userId, InventoryEventType.DISCARD, discarded.negate(), reason);
	}

	/** 잘못 등록한 재고를 지운다. 통계에서 빠지고 변경 이력에는 남는다. */
	public InventoryEvent delete(Long userId) {
		if (status == ItemStatus.DELETED) {
			throw ApiException.notFound("ITEM_NOT_FOUND", "재고를 찾을 수 없습니다.");
		}
		BigDecimal removed = status == ItemStatus.ACTIVE ? quantity.negate() : BigDecimal.ZERO;
		status = ItemStatus.DELETED;
		return new InventoryEvent(id, userId, InventoryEventType.DELETE, removed, null);
	}

	/**
	 * 정보를 고친다. null인 값은 바꾸지 않는다.
	 * @param reestimate 분류·보관 위치가 바뀌었고 유통기한이 추정값이면 다시 계산한 날짜
	 * @return 수량이 바뀌었으면 ADJUST 이벤트, 아니면 null
	 */
	public InventoryEvent update(Long userId, Changes changes, LocalDate reestimate) {
		requireActive();
		if (changes.name() != null) {
			name = changes.name();
		}
		if (changes.category() != null) {
			category = changes.category();
		}
		if (changes.unit() != null) {
			unit = changes.unit();
		}
		if (changes.location() != null) {
			location = changes.location();
		}
		if (changes.expiresOn() != null) {
			expiresOn = changes.expiresOn();
			expiresOnEstimated = false;
		}
		else if (expiresOnEstimated && reestimate != null) {
			expiresOn = reestimate;
		}
		if (changes.quantity() != null && changes.quantity().compareTo(quantity) != 0) {
			requirePositive(changes.quantity());
			BigDecimal delta = changes.quantity().subtract(quantity);
			quantity = changes.quantity();
			return new InventoryEvent(id, userId, InventoryEventType.ADJUST, delta, null);
		}
		return null;
	}

	public boolean needsReestimate(Changes changes) {
		return expiresOnEstimated && changes.expiresOn() == null
				&& ((changes.category() != null && changes.category() != category)
						|| (changes.location() != null && changes.location() != location)
						|| (changes.name() != null && !changes.name().strip().equals(name)));
	}

	public void requireVersion(Long expected) {
		if (!Objects.equals(version, expected)) {
			throw new VersionConflictException();
		}
	}

	private void requireActive() {
		if (status != ItemStatus.ACTIVE) {
			throw ApiException.conflict("ITEM_NOT_ACTIVE", "이미 다 먹었거나 버린 재고입니다.");
		}
	}

	private static void requirePositive(BigDecimal amount) {
		if (amount == null || amount.signum() <= 0) {
			throw ApiException.badRequest("INVALID_QUANTITY", "수량은 0보다 커야 합니다.");
		}
	}

	public record Changes(String name, ItemCategory category, BigDecimal quantity, QuantityUnit unit,
			StorageLocation location, LocalDate expiresOn) {
	}

	/** 서비스가 최신 상태를 담아 409로 바꾼다. */
	public static class VersionConflictException extends RuntimeException {

		VersionConflictException() {
			super("version mismatch", null, false, false);
		}

	}

}
