package com.fridgebot.recipe;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 레시피 재료 이름과 재고 이름 비교. 띄어쓰기를 빼고 비교하고, 레시피 쪽에 꾸밈말이 붙은 경우
 * ("다진마늘", "진간장", "청양고추")는 재고 이름(2글자 이상)으로 끝나면 같은 재료로 본다.
 * 한 글자 이름("파", "무")은 다른 재료 이름 끝과 겹치기 쉬워("양파", "단무") 정확히 같을 때만 맞춘다.
 */
public final class RecipeNames {

	/** 같은 재료의 다른 이름. 왼쪽 이름으로 맞춘다 */
	static final Map<String, String> SYNONYMS = Map.of("달걀", "계란", "쇠고기", "소고기", "다시마물", "다시마",
			"대파흰부분", "대파");

	/** 재고에 없어도 있는 것으로 보는 재료 */
	static final Set<String> ALWAYS_AVAILABLE = Set.of("물", "찬물", "끓는물", "뜨거운물", "얼음", "얼음물");

	private RecipeNames() {
	}

	public static String normalize(String name) {
		return name == null ? "" : name.replaceAll("\\s+", "");
	}

	/** 재고 이름 목록을 비교용으로 바꾼다 */
	public static Set<String> owned(Collection<String> inventoryNames) {
		return inventoryNames.stream().map(RecipeNames::canonical).collect(Collectors.toSet());
	}

	/** 레시피 재료 이름(normalized)이 가진 재료 중 하나와 맞는가 */
	public static boolean isOwned(String ingredientName, Set<String> owned) {
		if (ingredientName == null || ingredientName.isEmpty()) {
			return false;
		}
		String name = canonical(ingredientName);
		if (owned.contains(name) || ALWAYS_AVAILABLE.contains(name)) {
			return true;
		}
		return owned.stream().anyMatch(item -> item.length() >= 2 && name.endsWith(item));
	}

	/** 물·얼음처럼 재고와 상관없이 늘 있는 재료인가 */
	public static boolean isAlwaysAvailable(String ingredientName) {
		return ingredientName != null && ALWAYS_AVAILABLE.contains(canonical(ingredientName));
	}

	/** 비교용 이름들과 그 다른 이름들 (DB의 재료 이름과 그대로 맞춰 볼 때: "계란" → "계란", "달걀") */
	public static Set<String> withSynonyms(Collection<String> canonicalNames) {
		Set<String> names = new HashSet<>(canonicalNames);
		SYNONYMS.forEach((other, main) -> {
			if (canonicalNames.contains(main)) {
				names.add(other);
			}
		});
		return names;
	}

	/** 비교에 쓰는 이름: 띄어쓰기를 빼고 같은 말(달걀=계란)을 하나로 (장보기 목록의 겹침 판단에도 쓴다) */
	public static String canonical(String name) {
		String normalized = normalize(name);
		return SYNONYMS.getOrDefault(normalized, normalized);
	}

}
