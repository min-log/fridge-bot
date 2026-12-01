package com.fridgebot.inventory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * @param daysLeft 오늘(한국 시간) 기준 유통기한까지 남은 일수. 지났으면 음수
 * @param expiresOnEstimated true면 사용자가 입력하지 않아 기본 일수로 계산한 날짜
 * @param version 수정·사용·폐기·삭제 요청에 그대로 돌려보낸다 (낙관적 락)
 */
public record InventoryItemView(Long id, String name, ItemCategory category, BigDecimal quantity,
		QuantityUnit unit, StorageLocation location, LocalDate purchasedOn, LocalDate expiresOn,
		boolean expiresOnEstimated, long daysLeft, ItemStatus status, Long version) {

	public static InventoryItemView of(InventoryItem item, LocalDate today) {
		return new InventoryItemView(item.getId(), item.getName(), item.getCategory(), item.getQuantity(),
				item.getUnit(), item.getLocation(), item.getPurchasedOn(), item.getExpiresOn(),
				item.isExpiresOnEstimated(), ChronoUnit.DAYS.between(today, item.getExpiresOn()), item.getStatus(),
				item.getVersion());
	}

}
