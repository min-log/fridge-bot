package com.fridgebot.chat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.fridgebot.inventory.InventoryItemRepository;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.ItemStatus;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.inventory.StorageLocation;
import com.fridgebot.receipt.Receipt;
import com.fridgebot.receipt.ReceiptRepository;
import com.fridgebot.receipt.ReceiptStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 대화 도구가 읽는 데이터. 가구 ID는 늘 서버가 정한 값으로만 받는다 */
@Service
@RequiredArgsConstructor
class ChatQueries {

	private final InventoryItemRepository inventoryItems;

	private final ReceiptRepository receipts;

	/** 남은 재고, 유통기한이 가까운 순서 */
	@Transactional(readOnly = true)
	List<Item> items(Long householdId) {
		return inventoryItems.search(householdId, ItemStatus.ACTIVE, null, null)
			.stream()
			.map(i -> new Item(i.getId(), i.getVersion(), i.getName(), i.getQuantity(), i.getUnit(), i.getLocation(),
					i.getExpiresOn()))
			.toList();
	}

	/** 확정한 영수증의 식비. to는 그날까지 포함 */
	@Transactional(readOnly = true)
	Spending spending(Long householdId, LocalDate from, LocalDate to) {
		List<Receipt> list = receipts.findWithItemsPurchasedBetween(householdId, ReceiptStatus.CONFIRMED, from,
				to.plusDays(1));
		BigDecimal total = list.stream().map(Receipt::spendingAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
		Map<ItemCategory, BigDecimal> byCategory = new EnumMap<>(ItemCategory.class);
		list.stream()
			.flatMap(r -> r.getItems().stream())
			.forEach(item -> byCategory.merge(item.getCategory(), item.getAmount(), BigDecimal::add));
		return new Spending(list.size(), total, byCategory);
	}

	record Item(Long id, Long version, String name, BigDecimal quantity, QuantityUnit unit, StorageLocation location,
			LocalDate expiresOn) {
	}

	record Spending(int receiptCount, BigDecimal total, Map<ItemCategory, BigDecimal> byCategory) {
	}

}
