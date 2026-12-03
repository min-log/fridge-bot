package com.fridgebot.spending;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.receipt.Receipt;
import com.fridgebot.receipt.ReceiptLine;
import com.fridgebot.spending.MonthlySpending.CategoryAmount;
import org.junit.jupiter.api.Test;

class MonthlySpendingTest {

	static final YearMonth DEC = YearMonth.of(2026, 12);

	static Receipt receipt(String total, ReceiptLine... lines) {
		Receipt receipt = new Receipt(1L, 2L, "1/a.jpg", "a".repeat(64));
		receipt.parsed("마트", LocalDate.of(2026, 12, 1), total == null ? null : new BigDecimal(total), List.of(lines));
		return receipt;
	}

	static ReceiptLine line(ItemCategory category, String amount) {
		return new ReceiptLine("x", "x", category, BigDecimal.ONE, QuantityUnit.PIECE, null, new BigDecimal(amount),
				false);
	}

	@Test
	void totalUsesReceiptTotalOrItemsSumAndComparesWithPreviousMonth() {
		MonthlySpending spending = MonthlySpending.of(DEC,
				List.of(receipt("9000", line(ItemCategory.MEAT, "6000"), line(ItemCategory.VEGETABLE, "3500")),
						receipt(null, line(ItemCategory.VEGETABLE, "3000"))),
				List.of(receipt("10000", line(ItemCategory.MEAT, "10000"))));

		assertThat(spending.total()).as("할인 반영 합계 9000 + 합계를 못 읽은 영수증의 품목 합 3000").isEqualByComparingTo("12000");
		assertThat(spending.previousTotal()).isEqualByComparingTo("10000");
		assertThat(spending.changePercent()).isEqualTo(20);
		assertThat(spending.categories()).extracting(CategoryAmount::category)
			.as("품목 금액을 분류별로 더해 큰 것부터")
			.containsExactly(ItemCategory.VEGETABLE, ItemCategory.MEAT);
		assertThat(spending.categories().getFirst().amount()).isEqualByComparingTo("6500");
		assertThat(spending.receipts()).hasSize(2);
	}

	@Test
	void noChangeRateWithoutPreviousSpendingAndRoundsRate() {
		MonthlySpending empty = MonthlySpending.of(DEC, List.of(), List.of());
		assertThat(empty.total()).isEqualByComparingTo("0");
		assertThat(empty.changePercent()).isNull();
		assertThat(empty.categories()).isEmpty();

		MonthlySpending down = MonthlySpending.of(DEC, List.of(receipt("2000", line(ItemCategory.EGG, "2000"))),
				List.of(receipt("3000", line(ItemCategory.EGG, "3000"))));
		assertThat(down.changePercent()).as("-33.3%").isEqualTo(-33);
	}

}
