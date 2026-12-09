package com.fridgebot.recommend;

import java.util.List;

/**
 * 추천 후보 레시피 하나와 우리 냉장고와 맞춰 본 결과
 * @param ingredientCount 이름을 나눈 재료 수 (물처럼 늘 있는 재료 포함)
 * @param owned 냉장고에 있는 재료 (늘 있는 재료는 빼고)
 * @param expiring 그중 유통기한이 가까운 재료
 * @param missing 없는 재료
 * @param similarity 벡터 검색 유사도 (벡터로 찾지 않았으면 0)
 */
record Candidate(Long recipeId, String title, int ingredientCount, List<String> owned, List<String> expiring,
		List<String> missing, double similarity) {

	/** 레시피 화면의 "N개 중 M개 있어요"와 같은 셈 (늘 있는 재료 포함) */
	int ownedCount() {
		return ingredientCount - missing.size();
	}

	/**
	 * 임박 재료를 쓸수록, 가진 재료가 많을수록, 모자란 재료가 적을수록 앞에 둔다. 벡터 유사도는 비슷한 후보의 앞뒤를 가른다
	 */
	double score() {
		return 3.0 * expiring.size() + owned.size() - 0.5 * missing.size() + 2.0 * similarity;
	}

	/** AI 없이도 붙일 수 있는 이유 */
	String ruleReason() {
		StringBuilder reason = new StringBuilder();
		if (!expiring.isEmpty()) {
			List<String> first = expiring.stream().limit(2).toList();
			reason.append(String.join("·", first)).append(object(first.getLast())).append(" 먼저 쓸 수 있어요. ");
		}
		else if (!owned.isEmpty()) {
			List<String> first = owned.stream().limit(2).toList();
			reason.append(String.join("·", first)).append(object(first.getLast())).append(" 쓸 수 있어요. ");
		}
		reason.append(missing.isEmpty() ? "재료가 다 있어요." : missing.size() + "개만 더 있으면 돼요.");
		return reason.toString();
	}

	/** 받침이 있으면 "을", 없으면 "를" */
	static String object(String word) {
		char last = word.charAt(word.length() - 1);
		if (last < '가' || last > '힣') {
			return "을(를)";
		}
		return (last - '가') % 28 == 0 ? "를" : "을";
	}

}
