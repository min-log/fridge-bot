package com.fridgebot.recommend;

import java.util.List;

/** 메뉴 추천 응답 */
public final class RecommendationViews {

	private RecommendationViews() {
	}

	/**
	 * @param reason 추천 이유 (AI가 썼거나 규칙으로 만든 한 문장)
	 * @param expiring 이 레시피가 쓰는 유통기한 임박 재료
	 */
	public record Item(Long recipeId, String title, String reason, int ingredientCount, int ownedCount,
			List<String> expiring) {
	}

	/**
	 * @param items 많아야 3개. 냉장고가 비었거나 맞는 레시피가 없으면 빈 목록
	 * @param expiring 냉장고의 유통기한 임박 재료 (화면 안내용)
	 * @param source AI(AI가 골라 이유를 씀), RULE(AI 없이 점수 순), EMPTY_FRIDGE(냉장고가 빔)
	 */
	public record Result(List<Item> items, List<String> expiring, String source) {
	}

	/** GET /api/recommendations/today: 오늘 받은 추천 (홈 노출용). 받은 적 없으면 빈 목록 */
	public record Today(List<Item> items) {
	}

}
