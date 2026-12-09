package com.fridgebot.shopping;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

import com.fridgebot.common.ApiException;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.recipe.RecipeNames;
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
 * 장보기 목록의 재료 하나 (설계 2.9, ADR 0013). 체크하면 재고와 이어지고, 체크를 취소하면 끊긴다.
 * 재고를 만들고 지우는 것은 서비스가 하고, 여기서는 상태 규칙만 지킨다
 */
@Entity
@Table(name = "shopping_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShoppingItem {

	public static final int MAX_NAME = 100;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long householdId;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private String normalizedName;

	private String amountText;

	private BigDecimal quantity;

	@Enumerated(EnumType.STRING)
	private QuantityUnit unit;

	private Long recipeId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ShoppingStatus status;

	private Long inventoryItemId;

	private Long createdBy;

	private Instant boughtAt;

	@Version
	private Long version;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;

	/**
	 * @param amountText 화면에 보일 양 (없으면 null)
	 * @param quantity 재고에 넣을 때 쓸 양. 단위를 나누지 못했으면 null
	 * @param recipeId 레시피에서 담았으면 그 레시피
	 */
	public ShoppingItem(Long householdId, String name, String amountText, BigDecimal quantity, QuantityUnit unit,
			Long recipeId, Long createdBy) {
		String stripped = name == null ? "" : name.strip();
		if (stripped.isEmpty() || stripped.length() > MAX_NAME) {
			throw ApiException.badRequest("INVALID_SHOPPING_ITEM", "재료 이름은 1~100자로 적어 주세요.");
		}
		boolean usable = quantity != null && quantity.signum() > 0 && unit != null;
		this.householdId = householdId;
		this.name = stripped;
		this.normalizedName = key(stripped);
		this.amountText = amountText == null || amountText.isBlank() ? null : amountText.strip();
		this.quantity = usable ? quantity : null;
		this.unit = usable ? unit : null;
		this.recipeId = recipeId;
		this.createdBy = createdBy;
		this.status = ShoppingStatus.TODO;
	}

	/** 겹침을 판단하는 이름 ("달걀"과 "계란", "깐 마늘"과 "깐마늘"을 같게) */
	public static String key(String name) {
		return RecipeNames.canonical(name);
	}

	/** 샀음: 만든 재고와 잇는다 */
	public void bought(Long inventoryItemId, Instant now) {
		if (status != ShoppingStatus.TODO) {
			throw ApiException.conflict("SHOPPING_ITEM_ALREADY_BOUGHT", "이미 산 것으로 표시했어요.");
		}
		this.status = ShoppingStatus.BOUGHT;
		this.inventoryItemId = Objects.requireNonNull(inventoryItemId, "inventoryItemId");
		this.boughtAt = now;
	}

	/**
	 * 체크 취소: 다시 살 것으로 되돌린다.
	 * @return 지워야 할 재고 (재고가 이미 지워졌으면 null)
	 */
	public Long unbought() {
		if (status != ShoppingStatus.BOUGHT) {
			throw ApiException.conflict("SHOPPING_ITEM_NOT_BOUGHT", "아직 사지 않은 재료예요.");
		}
		Long linked = inventoryItemId;
		this.status = ShoppingStatus.TODO;
		this.inventoryItemId = null;
		this.boughtAt = null;
		return linked;
	}

	public void requireVersion(Long expected) {
		if (!Objects.equals(version, expected)) {
			throw ApiException.conflict("VERSION_CONFLICT", "다른 곳에서 먼저 바뀌었습니다. 최신 내용을 확인해 주세요.");
		}
	}

}
