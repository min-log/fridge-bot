package com.fridgebot.receipt;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.fridgebot.inventory.InventoryItemView;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;

/**
 * @param failureReason status = FAILED 일 때의 고정 코드 (AI_UNAVAILABLE, PARSE_FAILED, NO_ITEMS 등)
 * @param itemsTotal 품목 금액 합
 * @param totalMismatch 품목 금액 합과 합계가 5%보다 많이 다르면 true (화면에서 경고)
 * @param editedAt 사용자가 인식 결과를 고친 시각. 없으면 AI 결과 그대로
 * @param version 수정·확정 요청에 그대로 돌려보낸다 (낙관적 락)
 * @param confirmedAt 확정한 시각. 있으면 재고·지출에 반영된 영수증
 */
public record ReceiptView(Long id, ReceiptStatus status, String failureReason, String storeName,
		LocalDate purchasedOn, BigDecimal totalAmount, BigDecimal itemsTotal, boolean totalMismatch, List<Item> items,
		Instant editedAt, Long version, Instant confirmedAt, Instant createdAt) {

	public record Item(Long id, String rawName, String name, ItemCategory category, BigDecimal quantity,
			QuantityUnit unit, BigDecimal unitPrice, BigDecimal amount, boolean excluded) {
	}

	public static ReceiptView of(Receipt receipt) {
		List<Item> items = receipt.getItems()
			.stream()
			.map(i -> new Item(i.getId(), i.getRawName(), i.getName(), i.getCategory(), i.getQuantity(), i.getUnit(),
					i.getUnitPrice(), i.getAmount(), i.isExcluded()))
			.toList();
		return new ReceiptView(receipt.getId(), receipt.getStatus(), receipt.getFailureReason(),
				receipt.getStoreName(), receipt.getPurchasedOn(), receipt.getTotalAmount(), receipt.itemsTotal(),
				receipt.totalMismatch(), items, receipt.getEditedAt(), receipt.getVersion(), receipt.getConfirmedAt(),
				receipt.getCreatedAt());
	}

	/** 목록용. 품목은 빼고 개수만 */
	public record Summary(Long id, ReceiptStatus status, String storeName, LocalDate purchasedOn,
			BigDecimal totalAmount, int itemCount, Instant createdAt) {

		public static Summary of(Receipt receipt) {
			return new Summary(receipt.getId(), receipt.getStatus(), receipt.getStoreName(), receipt.getPurchasedOn(),
					receipt.getTotalAmount(), receipt.getItems().size(), receipt.getCreatedAt());
		}

	}

	/** 확정 응답: 확정한 영수증과 그때 담은 재고 (다시 호출하면 같은 재고의 지금 상태) */
	public record Confirmed(ReceiptView receipt, List<InventoryItemView> items) {
	}

	/** 업로드·다시 시도 응답 (202) */
	public record Accepted(Long id, ReceiptStatus status) {
	}

}
