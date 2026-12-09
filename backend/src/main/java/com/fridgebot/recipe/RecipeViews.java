package com.fridgebot.recipe;

import java.math.BigDecimal;
import java.util.List;

import com.fridgebot.inventory.QuantityUnit;

/** 레시피 API 응답 */
public final class RecipeViews {

	/** 공공 레시피 DB의 출처 표시 (이용 조건) */
	public static final String PUBLIC_DB_ATTRIBUTION = "식품의약품안전처 조리식품의 레시피 DB";

	private RecipeViews() {
	}

	/**
	 * @param ingredientCount 이름을 나눈 재료 수
	 * @param ownedCount 그중 우리 냉장고에 있는 재료 수
	 */
	public record Summary(Long id, String title, String category, RecipeSource source, int ingredientCount,
			int ownedCount) {
	}

	public record Page(List<Summary> items, boolean hasNext) {
	}

	/**
	 * @param name 나누지 못한 줄은 null (rawText만 보여 줌)
	 * @param owned 우리 냉장고에 있는지 (물처럼 늘 있는 것도 true)
	 * @param inShoppingList 장보기 목록에 살 것으로 담겨 있는지
	 */
	public record Ingredient(String section, String name, String amountText, String rawText, boolean owned,
			boolean inShoppingList) {
	}

	/** 장보기에 담을 재료 하나. quantity·unit은 나누지 못했으면 null */
	public record MissingIngredient(String name, String amountText, BigDecimal quantity, QuantityUnit unit) {
	}

	public record Missing(Long recipeId, String title, List<MissingIngredient> ingredients) {
	}

	/**
	 * @param attribution 출처 표시. 공공 레시피 DB면 기관·DB 이름
	 * @param sourceUrls AI가 정리한 레시피의 참고 링크. 없으면 빈 목록
	 * @param saved 우리 가구가 찜했는지
	 */
	public record Detail(Long id, String title, String category, RecipeSource source, String attribution,
			List<Ingredient> ingredients, int ingredientCount, int ownedCount, List<String> steps,
			List<String> sourceUrls, boolean saved) {
	}

}
