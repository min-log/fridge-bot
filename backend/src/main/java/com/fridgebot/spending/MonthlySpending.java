package com.fridgebot.spending;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.receipt.Receipt;

/**
 * 한 달 식비. 확정한 영수증만, 구매일 기준 달로 센다.
 *
 * @param total 영수증 합계의 합 (할인 반영. 합계를 못 읽은 영수증은 품목 금액 합)
 * @param previousTotal 전월 합계
 * @param changePercent 전월 대비 증감률(%, 반올림). 전월 지출이 없으면 null
 * @param categories 품목 금액을 분류별로 더한 값, 큰 것부터. 할인이 품목에 나뉘지 않아 합이 total과 다를 수 있다
 * @param receipts 그달 영수증, 최근 것부터
 */
public record MonthlySpending(YearMonth month, BigDecimal total, BigDecimal previousTotal, Integer changePercent,
		List<CategoryAmount> categories, List<ReceiptAmount> receipts) {

	public record CategoryAmount(ItemCategory category, BigDecimal amount) {
	}

	public record ReceiptAmount(Long id, String storeName, LocalDate purchasedOn, BigDecimal amount) {
	}

	public static MonthlySpending of(YearMonth month, List<Receipt> receipts, List<Receipt> previousReceipts) {
		BigDecimal total = sum(receipts);
		BigDecimal previousTotal = sum(previousReceipts);
		Integer changePercent = previousTotal.signum() == 0 ? null
				: total.subtract(previousTotal)
					.multiply(BigDecimal.valueOf(100))
					.divide(previousTotal, 0, RoundingMode.HALF_UP)
					.intValueExact();

		Map<ItemCategory, BigDecimal> byCategory = new EnumMap<>(ItemCategory.class);
		receipts.stream()
			.flatMap(r -> r.getItems().stream())
			.forEach(item -> byCategory.merge(item.getCategory(), item.getAmount(), BigDecimal::add));
		List<CategoryAmount> categories = byCategory.entrySet()
			.stream()
			.map(e -> new CategoryAmount(e.getKey(), e.getValue()))
			.sorted(Comparator.comparing(CategoryAmount::amount).reversed())
			.toList();

		List<ReceiptAmount> list = receipts.stream()
			.map(r -> new ReceiptAmount(r.getId(), r.getStoreName(), r.getPurchasedOn(), r.spendingAmount()))
			.toList();
		return new MonthlySpending(month, total, previousTotal, changePercent, categories, list);
	}

	private static BigDecimal sum(List<Receipt> receipts) {
		return receipts.stream().map(Receipt::spendingAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

}
