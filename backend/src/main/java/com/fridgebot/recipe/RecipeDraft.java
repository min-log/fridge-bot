package com.fridgebot.recipe;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * AI가 정리한 레시피 초안 (설계 2.8, ADR 0012). 저장하기 전에 코드 규칙으로 검사한다.
 * 같은 모델에게 괜찮은지 다시 묻지 않는다: 형식과 식품 안전은 규칙으로 본다.
 */
public record RecipeDraft(String title, List<Ingredient> ingredients, List<String> steps) {

	static final int MAX_TITLE = 30;

	static final int MAX_INGREDIENTS = 30;

	static final int MIN_STEPS = 2;

	static final int MAX_STEPS = 15;

	static final int MAX_STEP_LENGTH = 300;

	/** 들어 있으면 익히는 단계가 있어야 하는 재료 (이름에 들어 있는지로 본다) */
	static final List<String> RAW_RISK_WORDS = List.of("고기", "돼지", "소고기", "쇠고기", "닭", "오리", "삼겹", "목살", "갈비", "차돌",
			"등심", "안심", "다짐육", "새우", "오징어", "조개", "홍합", "낙지", "문어", "주꾸미", "쭈꾸미", "생선", "고등어", "갈치", "꽃게", "대게",
			"전복", "바지락", "관자", "생굴", "달걀", "계란");

	/** 위 재료를 익히는 말 */
	static final List<String> HEATING_WORDS = List.of("굽", "구워", "구운", "볶", "끓", "삶", "익", "튀기", "튀겨", "찌", "쪄", "데치",
			"데쳐", "가열", "지져", "지지", "부치", "부쳐", "졸이", "졸여", "조려", "조리", "오븐", "에어프라이어", "전자레인지", "그릴");

	/** 익히지 않아도 되는 가공품 (이름이 위 단어를 품고 있어도 빼고 본다) */
	static final Set<String> PROCESSED = Set.of("굴소스", "참치액", "멸치액젓", "새우젓", "까나리액젓", "다시다", "치킨스톡", "소고기다시다");

	/** 단계 앞 번호 ("1. ", "2) ", "3 . ") */
	private static final Pattern STEP_NUMBER = Pattern.compile("^\\s*\\d+\\s*[.)]\\s*");

	public record Ingredient(String name, String amount) {
	}

	/**
	 * 작은 모델이 자주 하는 실수를 고친 초안: 단계 앞 번호를 떼고(화면이 번호를 붙인다),
	 * 같은 단계가 되풀이되면 처음 것만 남긴다. 고친 뒤에도 규칙은 그대로 검사한다
	 */
	public RecipeDraft tidy() {
		if (steps == null) {
			return this;
		}
		Set<String> seen = new LinkedHashSet<>();
		List<String> clean = new ArrayList<>();
		for (String step : steps) {
			String text = step == null ? "" : STEP_NUMBER.matcher(step).replaceFirst("").strip();
			if (!text.isEmpty() && seen.add(RecipeNames.normalize(text))) {
				clean.add(text);
			}
		}
		return new RecipeDraft(title, ingredients, clean);
	}

	/** 규칙에 어긋난 점. 비어 있으면 저장해도 된다 */
	public List<String> problems() {
		List<String> problems = new ArrayList<>();
		if (blank(title) || title.strip().length() > MAX_TITLE) {
			problems.add("이름은 1~" + MAX_TITLE + "자");
		}
		List<Ingredient> items = ingredients == null ? List.of() : ingredients;
		if (items.isEmpty() || items.size() > MAX_INGREDIENTS) {
			problems.add("재료는 1~" + MAX_INGREDIENTS + "개");
		}
		if (items.stream().anyMatch(i -> i == null || blank(i.name()) || i.name().strip().length() > 30
				|| (i.amount() != null && i.amount().strip().length() > 30))) {
			problems.add("재료 이름은 1~30자, 양은 30자 이하");
		}
		List<String> stepList = steps == null ? List.of() : steps;
		if (stepList.size() < MIN_STEPS || stepList.size() > MAX_STEPS) {
			problems.add("단계는 " + MIN_STEPS + "~" + MAX_STEPS + "개");
		}
		if (stepList.stream().anyMatch(s -> blank(s) || s.strip().length() < 2 || s.strip().length() > MAX_STEP_LENGTH)) {
			problems.add("단계는 2~" + MAX_STEP_LENGTH + "자");
		}
		if (needsHeating(items) && stepList.stream().noneMatch(RecipeDraft::heats)) {
			problems.add("고기·해산물·달걀을 익히는 단계가 없음");
		}
		return problems;
	}

	/** 저장할 재료 줄. 양은 공공 레시피와 같은 규칙으로 숫자·단위를 나눈다 */
	List<IngredientLine> lines() {
		return ingredients.stream().map(i -> {
			String raw = (i.name().strip() + " " + (i.amount() == null ? "" : i.amount().strip())).strip();
			return IngredientParser.parseItem(null, raw);
		}).toList();
	}

	List<String> cleanSteps() {
		return steps.stream().map(String::strip).toList();
	}

	static boolean needsHeating(List<Ingredient> items) {
		return items.stream()
			.filter(i -> i != null && i.name() != null)
			.map(i -> RecipeNames.normalize(i.name()))
			.filter(name -> !PROCESSED.contains(name))
			.anyMatch(name -> RAW_RISK_WORDS.stream().anyMatch(name::contains));
	}

	static boolean heats(String step) {
		return step != null && HEATING_WORDS.stream().anyMatch(step::contains);
	}

	private static boolean blank(String text) {
		return text == null || text.isBlank();
	}

}
