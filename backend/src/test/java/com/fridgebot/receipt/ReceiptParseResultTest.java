package com.fridgebot.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import com.fridgebot.ingredient.IngredientCatalog;
import com.fridgebot.ingredient.IngredientCatalog.Ingredient;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.receipt.ReceiptParseResult.Line;
import org.junit.jupiter.api.Test;

class ReceiptParseResultTest {

	static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

	static Line line(String name, String category, String quantity, String unit, String amount, Boolean food) {
		return new Line(name + " 원문", name, category, quantity == null ? null : new BigDecimal(quantity), unit, null,
				amount == null ? null : new BigDecimal(amount), food);
	}

	static ReceiptParseResult result(Line... lines) {
		return new ReceiptParseResult(null, null, null, Arrays.asList(lines));
	}

	@Test
	void unknownCategoryAndUnitFallBack() {
		List<ReceiptLine> lines = result(line("젤리", "SNACK", "1", "BOX", "1500", true)).lines();

		assertThat(lines).singleElement().satisfies(l -> {
			assertThat(l.category()).isEqualTo(ItemCategory.ETC);
			assertThat(l.unit()).isEqualTo(QuantityUnit.PIECE);
		});
	}

	@Test
	void dropsLinesWithoutPositiveQuantityOrAmountOrName() {
		List<ReceiptLine> lines = result(line("할인", "ETC", "1", "PIECE", "-500", true),
				line("우유", "dairy", "0", "PIECE", "2800", true), line("두부", "TOFU_BEAN", "2", "piece", "4000", true),
				new Line(" ", " ", "ETC", BigDecimal.ONE, "PIECE", null, BigDecimal.TEN, true),
				new Line("국산콩 콩나물", " ", "VEGETABLE", BigDecimal.ONE, "PIECE", null, BigDecimal.TEN, true), null)
			.lines();

		assertThat(lines).extracting(ReceiptLine::name).as("이름이 비면 영수증 원문을 쓴다").containsExactly("두부", "국산콩 콩나물");
		assertThat(lines.getFirst().unit()).as("소문자도 받음").isEqualTo(QuantityUnit.PIECE);
	}

	@Test
	void nonFoodIsExcludedFromInventory() {
		assertThat(result(line("봉투", "ETC", "1", "PIECE", "500", false)).lines()).singleElement()
			.extracting(ReceiptLine::excluded)
			.isEqualTo(true);
		assertThat(result(line("우유", "DAIRY", "1", "PIECE", "2800", null)).lines()).singleElement()
			.extracting(ReceiptLine::excluded)
			.as("모르면 재고에 넣는 쪽")
			.isEqualTo(false);
	}

	@Test
	void ignoresInvalidOrFutureDatesAndNegativeTotal() {
		assertThat(new ReceiptParseResult(null, "2026-12-01", null, null).purchasedOn(TODAY))
			.isEqualTo(LocalDate.of(2026, 12, 1));
		assertThat(new ReceiptParseResult(null, "2026-12-03", null, null).purchasedOn(TODAY)).isNull();
		assertThat(new ReceiptParseResult(null, "26.12.01", null, null).purchasedOn(TODAY)).isNull();
		assertThat(new ReceiptParseResult(null, null, new BigDecimal("-1"), null).total()).isNull();
		assertThat(new ReceiptParseResult("  ", null, null, null).store()).isNull();
		assertThat(new ReceiptParseResult(null, null, null, null).lines()).isEmpty();
	}

	@Test
	void detectsImageTypeFromBytesNotFileName() {
		assertThat(ReceiptImageType.detect(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0 }))
			.contains(ReceiptImageType.JPEG);
		assertThat(ReceiptImageType.detect(new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A }))
			.contains(ReceiptImageType.PNG);
		assertThat(ReceiptImageType.detect("RIFF1234WEBPVP8 ".getBytes())).contains(ReceiptImageType.WEBP);
		assertThat(ReceiptImageType.detect("....ftypheic".getBytes())).as("HEIC").isEmpty();
		assertThat(ReceiptImageType.detect(new byte[0])).isEmpty();
	}

	static final IngredientCatalog CATALOG = new IngredientCatalog(List.of(new Ingredient("마늘", null, ItemCategory.VEGETABLE),
			new Ingredient("두부", null, ItemCategory.TOFU_BEAN)));

	@Test
	void ingredientListFillsMissingOrEtcCategoryAndMarksFood() {
		List<ReceiptLine> lines = result(line("깐마늘", null, "1", "PIECE", "3200", null),
				line("콩두부", "ETC", "1", "PIECE", "2500", false), line("비비고 왕교자", null, "1", "PIECE", "8980", null),
				line("봉투", null, "1", "PIECE", "490", null))
			.lines(CATALOG);

		assertThat(lines).extracting(ReceiptLine::category)
			.containsExactly(ItemCategory.VEGETABLE, ItemCategory.TOFU_BEAN, ItemCategory.ETC, ItemCategory.ETC);
		// 목록에 있으면 먹는 것. 없고 묻지 않았으면 봉투 같은 말이 들어간 것만 제외
		assertThat(lines).extracting(ReceiptLine::excluded).containsExactly(false, false, false, true);
	}

	@Test
	void modelCategoryAndFoodWinWhenGivenAndNotInList() {
		List<ReceiptLine> lines = result(line("마늘", "SAUCE", "1", "PIECE", "3200", true),
				line("세탁 세제", "ETC", "1", "PIECE", "5000", false))
			.lines(CATALOG);

		assertThat(lines).extracting(ReceiptLine::category).containsExactly(ItemCategory.SAUCE, ItemCategory.ETC);
		assertThat(lines).extracting(ReceiptLine::excluded).containsExactly(false, true);
	}

}
