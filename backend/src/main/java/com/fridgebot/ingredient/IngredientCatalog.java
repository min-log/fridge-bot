package com.fridgebot.ingredient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fridgebot.inventory.ItemCategory;

/**
 * 재료 이름 → 분류. 프론트 재료 검색과 같은 목록(흔한 재료 + 공공데이터 원재료)을 쓴다 (ADR 0018, ADR 0024).
 * AI가 읽은 영수증 품목의 분류를 규칙으로 맞추는 데 쓴다. 작은 로컬 모델은 글자는 읽어도 분류를 자주 틀려서다.
 */
public final class IngredientCatalog {

	public static final IngredientCatalog EMPTY = new IngredientCatalog(List.of());

	/**
	 * 먹지 않는 물건에 흔히 들어가는 말. 모델에게 식품 여부를 묻지 않을 때(로컬 모델) 재고 제외 표시에 쓴다.
	 * 한 글자 말("랩")은 다른 이름("크랩")에 섞여 들어가 넣지 않는다
	 */
	static final List<String> NON_FOOD_WORDS = List.of("봉투", "비닐", "세제", "휴지", "물티슈", "키친타월", "건전지", "지퍼백",
			"수세미", "고무장갑", "칫솔", "치약", "샴푸", "린스", "바디워시", "마스크", "종이컵", "일회용", "호일", "위생랩", "생리대",
			"기저귀");

	/** 목록의 재료 하나. alias는 다른 이름 (없으면 null) */
	public record Ingredient(String name, String alias, ItemCategory category) {
	}

	/** 띄어쓰기를 뺀 이름·별칭 → 재료. 앞에 둔 목록(흔한 재료)이 이긴다 */
	private final Map<String, Ingredient> byName = new LinkedHashMap<>();

	/** 끝 맞춤에 쓸 이름. 긴 이름부터 ("돼지고기"가 "고기"보다 먼저) */
	private final List<Map.Entry<String, Ingredient>> bySuffix;

	/** @param ingredients 앞에 둔 재료가 같은 이름에서 이긴다 */
	public IngredientCatalog(List<Ingredient> ingredients) {
		for (Ingredient ingredient : ingredients) {
			byName.putIfAbsent(compact(ingredient.name()), ingredient);
			if (ingredient.alias() != null && !ingredient.alias().isBlank()) {
				byName.putIfAbsent(compact(ingredient.alias()), ingredient);
			}
		}
		List<Map.Entry<String, Ingredient>> suffix = new ArrayList<>();
		byName.forEach((key, ingredient) -> {
			if (key.length() >= 2) {
				suffix.add(Map.entry(key, ingredient));
			}
		});
		// 안정 정렬이라 길이가 같으면 앞에 둔 목록이 먼저
		suffix.sort(Comparator.comparingInt((Map.Entry<String, Ingredient> e) -> e.getKey().length()).reversed());
		this.bySuffix = List.copyOf(suffix);
	}

	/**
	 * 이름(띄어쓰기 무시)이나 별칭이 같은 재료, 없으면 이름이 그 재료로 끝나는 것 중 가장 긴 재료.
	 * 끝 맞춤은 레시피 재료 보유 판단과 같은 규칙이다: "깐마늘" → 마늘, "콩두부" → 두부.
	 * 한 글자 재료("파", "쌀")는 끝 맞춤에 쓰지 않는다 ("양파"가 "파"가 되지 않게)
	 */
	public Optional<Ingredient> find(String name) {
		if (name == null) {
			return Optional.empty();
		}
		String key = compact(name);
		if (key.isEmpty()) {
			return Optional.empty();
		}
		Ingredient exact = byName.get(key);
		if (exact != null) {
			return Optional.of(exact);
		}
		return bySuffix.stream().filter(e -> key.endsWith(e.getKey())).map(Map.Entry::getValue).findFirst();
	}

	/** 먹지 않는 물건으로 보이는 이름 (영수증 원문이나 재고 이름) */
	public static boolean looksNonFood(String text) {
		if (text == null) {
			return false;
		}
		String key = compact(text);
		return NON_FOOD_WORDS.stream().anyMatch(key::contains);
	}

	public int size() {
		return byName.size();
	}

	static String compact(String value) {
		return value.replaceAll("\\s+", "");
	}

}
