package com.fridgebot.recipe;

import java.math.BigDecimal;

import com.fridgebot.inventory.QuantityUnit;

/**
 * 레시피 재료 한 줄을 나눈 결과.
 *
 * @param section 묶음 이름 (예: 양념장, 고명). 없으면 null
 * @param rawText 원문 ("돼지고기 200g(앞다리살)")
 * @param name 재료 이름. 나누지 못했으면 null
 * @param amountText 화면에 보여 줄 양 ("200g", "1큰술", "약간"). 없으면 null
 * @param quantity 재고 단위로 바꿀 수 있는 양. 큰술·컵처럼 목록에 없는 단위면 null
 * @param unit 재고 단위. quantity와 함께 있거나 함께 없다
 */
public record IngredientLine(String section, String rawText, String name, String amountText, BigDecimal quantity,
		QuantityUnit unit) {

	public boolean hasName() {
		return name != null;
	}

	public boolean hasQuantity() {
		return quantity != null;
	}

	/** 띄어쓰기를 뺀 이름. 재고 이름과 비교할 때 쓴다 */
	public String normalizedName() {
		return name == null ? null : RecipeNames.normalize(name);
	}

}
