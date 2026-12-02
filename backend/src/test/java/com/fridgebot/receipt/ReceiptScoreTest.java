package com.fridgebot.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import com.fridgebot.receipt.ReceiptScore.Expected;
import com.fridgebot.receipt.ReceiptScore.Expected.Item;
import org.junit.jupiter.api.Test;

class ReceiptScoreTest {

	@Test
	void matchesByAmountAndChecksNameCategoryFood() {
		Expected expected = new Expected(new BigDecimal("8790"),
				List.of(new Item("두부", "TOFU_BEAN", new BigDecimal("2500"), true),
						new Item("우유", "DAIRY", new BigDecimal("5800"), true),
						new Item("종량제봉투", null, new BigDecimal("490"), false)));
		ReceiptParseResult result = new ReceiptParseResult("마트", "2026-11-30", new BigDecimal("8790"),
				List.of(line("국산콩두부", "TOFU_BEAN", "2500", true), line("흰우유", "BEVERAGE", "5800", true),
						line("비닐봉지", "ETC", "490", true), line("마늘", "VEGETABLE", "3200", true)));

		ReceiptScore score = ReceiptScore.of(expected, result);

		assertThat(score).isEqualTo(new ReceiptScore(3, 4, 3, 2, 2, 1, 3, 2, true));
	}

	@Test
	void prefersSameNameWhenAmountsRepeat() {
		Expected expected = new Expected(null, List.of(new Item("우유", null, new BigDecimal("2900"), null),
				new Item("두유", null, new BigDecimal("2900"), null)));
		ReceiptParseResult result = new ReceiptParseResult(null, null, null,
				List.of(line("두유", "BEVERAGE", "2900", true), line("우유", "DAIRY", "2900", true)));

		ReceiptScore score = ReceiptScore.of(expected, result);

		assertThat(score.matched()).isEqualTo(2);
		assertThat(score.nameMatched()).isEqualTo(2);
		assertThat(score.totalCorrect()).isFalse();
	}

	@Test
	void missingAmountIsNotMatched() {
		Expected expected = new Expected(new BigDecimal("1000"),
				List.of(new Item("두부", null, new BigDecimal("1000"), null)));
		ReceiptParseResult result = new ReceiptParseResult(null, null, new BigDecimal("1000"),
				List.of(line("두부", "PROCESSED", "1100", true)));

		ReceiptScore score = ReceiptScore.of(expected, result);

		assertThat(score.matched()).isZero();
		assertThat(score.totalCorrect()).isTrue();
	}

	private static ReceiptParseResult.Line line(String name, String category, String amount, boolean food) {
		return new ReceiptParseResult.Line(name, name, category, BigDecimal.ONE, "PIECE", null, new BigDecimal(amount),
				food);
	}

}
