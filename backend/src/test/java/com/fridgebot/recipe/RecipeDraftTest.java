package com.fridgebot.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import com.fridgebot.common.ApiException;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.recipe.RecipeDraft.Ingredient;
import org.junit.jupiter.api.Test;

class RecipeDraftTest {

	static RecipeDraft draft(List<Ingredient> ingredients, List<String> steps) {
		return new RecipeDraft("제육볶음", ingredients, steps);
	}

	@Test
	void passesWhenMeatIsCooked() {
		RecipeDraft draft = draft(List.of(new Ingredient("돼지고기 앞다리살", "300g"), new Ingredient("고추장", "2큰술")),
				List.of("고기에 양념을 버무린다.", "팬에 고기를 넣고 센 불에 볶는다."));

		assertThat(draft.problems()).isEmpty();
		assertThat(draft.lines()).extracting(IngredientLine::name, IngredientLine::quantity, IngredientLine::unit)
			.first()
			.isEqualTo(org.assertj.core.groups.Tuple.tuple("돼지고기 앞다리살", new BigDecimal("300"), QuantityUnit.G));
	}

	@Test
	void meatSeafoodOrEggNeedsAHeatingStep() {
		RecipeDraft raw = draft(List.of(new Ingredient("생새우", "10마리"), new Ingredient("레몬", "1개")),
				List.of("새우 껍질을 벗긴다.", "레몬즙을 뿌려 낸다."));
		assertThat(raw.problems()).contains("고기·해산물·달걀을 익히는 단계가 없음");

		RecipeDraft salad = draft(List.of(new Ingredient("양상추", "1통"), new Ingredient("굴소스", "1큰술")),
				List.of("양상추를 씻는다.", "소스를 뿌린다."));
		assertThat(salad.problems()).as("굴소스는 가공품").isEmpty();
	}

	@Test
	void tidyRemovesStepNumbersAndRepeatedSteps() {
		RecipeDraft draft = draft(List.of(new Ingredient("오징어", "1마리")),
				List.of("1. 오징어를 썰어요.", "2) 반죽에 넣어요.", "3. 팬에 부쳐요.", "4. 오징어를 썰어요.", "5 . 팬에  부쳐요.", " "));

		assertThat(draft.tidy().steps()).containsExactly("오징어를 썰어요.", "반죽에 넣어요.", "팬에 부쳐요.");
		assertThat(draft.tidy().problems()).isEmpty();
	}

	@Test
	void rejectsEmptyOrOversizedParts() {
		assertThat(draft(List.of(), List.of("하나", "둘")).problems()).contains("재료는 1~30개");
		assertThat(draft(List.of(new Ingredient("두부", "1모")), List.of("한 단계만")).problems())
			.contains("단계는 2~15개");
		assertThat(new RecipeDraft(" ", List.of(new Ingredient("두부", "1모")), List.of("자른다.", "담는다.")).problems())
			.contains("이름은 1~30자");
		assertThat(draft(List.of(new Ingredient("", "1모")), List.of("자른다.", "담는다.")).problems())
			.contains("재료 이름은 1~30자, 양은 30자 이하");
	}

	@Test
	void onlyGeneratedRecipesCanBeReportedAndBrokenDraftsAreNotSaved() {
		RecipeDraft ok = draft(List.of(new Ingredient("두부", "1모")), List.of("두부를 자른다.", "접시에 담는다."));
		Recipe generated = Recipe.generated(ok, List.of("https://blog.example/1"), 1L);
		assertThat(generated.getSource()).isEqualTo(RecipeSource.GENERATED);
		assertThat(generated.getExternalId()).isEqualTo("제육볶음");
		generated.report();
		assertThat(generated.isHidden()).isTrue();

		Recipe publicRecipe = Recipe.fromPublicDb("1", "두부조림", null, List.of("굽는다."), List.of());
		assertThatThrownBy(publicRecipe::report).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> Recipe.generated(draft(List.of(), List.of()), List.of(), 1L))
			.isInstanceOf(IllegalArgumentException.class);
	}

}
