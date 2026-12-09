package com.fridgebot.ingredient;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.fridgebot.ingredient.IngredientCatalog.Ingredient;
import com.fridgebot.inventory.ItemCategory;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class IngredientCatalogTest {

	IngredientCatalog catalog = new IngredientCatalog(List.of(new Ingredient("두부", null, ItemCategory.TOFU_BEAN),
			new Ingredient("파", null, ItemCategory.VEGETABLE), new Ingredient("돼지고기", null, ItemCategory.MEAT),
			new Ingredient("고기", null, ItemCategory.ETC), new Ingredient("새송이버섯", "큰느타리버섯", ItemCategory.VEGETABLE),
			new Ingredient("두부", null, ItemCategory.PROCESSED)));

	@Test
	void findsExactNameOrAliasIgnoringSpaces() {
		assertThat(catalog.find(" 두 부 ")).map(Ingredient::category).hasValue(ItemCategory.TOFU_BEAN);
		assertThat(catalog.find("큰느타리버섯")).map(Ingredient::name).hasValue("새송이버섯");
	}

	@Test
	void endingMatchPrefersLongestAndSkipsOneLetterNames() {
		assertThat(catalog.find("국산콩두부")).map(Ingredient::name).hasValue("두부");
		assertThat(catalog.find("한돈 돼지고기")).map(Ingredient::name).hasValue("돼지고기");
		assertThat(catalog.find("양파")).isEmpty();
		assertThat(catalog.find("비비고")).isEmpty();
		assertThat(catalog.find(null)).isEmpty();
	}

	@Test
	void earlierListWinsSameName() {
		assertThat(catalog.find("두부")).map(Ingredient::category).hasValue(ItemCategory.TOFU_BEAN);
	}

	@Test
	void nonFoodWords() {
		assertThat(IngredientCatalog.looksNonFood("종량제봉투 20L")).isTrue();
		assertThat(IngredientCatalog.looksNonFood("주방 세제")).isTrue();
		assertThat(IngredientCatalog.looksNonFood("킹크랩")).isFalse();
		assertThat(IngredientCatalog.looksNonFood("왕교자")).isFalse();
	}

	@Test
	void loadsSharedListsFromClasspath() throws Exception {
		IngredientCatalog loaded = new IngredientCatalogConfig().ingredientCatalog(JsonMapper.builder().build());

		assertThat(loaded.size()).isGreaterThan(900);
		// 흔한 재료(두부·대파·계란)와 공공데이터(애호박)를 같이 쓴다
		assertThat(loaded.find("콩두부")).map(Ingredient::category).hasValue(ItemCategory.TOFU_BEAN);
		assertThat(loaded.find("대파")).map(Ingredient::category).hasValue(ItemCategory.VEGETABLE);
		assertThat(loaded.find("계란")).map(Ingredient::category).hasValue(ItemCategory.EGG);
		assertThat(loaded.find("깐마늘")).map(Ingredient::category).hasValue(ItemCategory.VEGETABLE);
		assertThat(loaded.find("애호박")).map(Ingredient::category).hasValue(ItemCategory.VEGETABLE);
	}

}
