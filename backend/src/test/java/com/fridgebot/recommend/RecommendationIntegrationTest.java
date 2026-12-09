package com.fridgebot.recommend;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.recipe.IngredientLine;
import com.fridgebot.recipe.Recipe;
import com.fridgebot.recipe.RecipeEmbeddingJob;
import com.fridgebot.recipe.RecipeRepository;
import com.fridgebot.support.IntegrationTestSupport;
import com.fridgebot.support.StubChatModel;
import com.fridgebot.support.StubEmbeddingModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 냉장고 재료로 메뉴 추천 (설계 2.6): 임베딩(가짜) + 재료 이름으로 후보를 찾고, 임박 재료를 쓰는 레시피를 앞에 두고,
 * AI는 후보 안에서만 고른다. 재료·레시피 이름에 테스트마다 다른 말을 붙여 다른 테스트의 레시피와 섞이지 않게 한다
 */
class RecommendationIntegrationTest extends IntegrationTestSupport {

	@Autowired
	HouseholdService householdService;

	@Autowired
	RecipeRepository recipes;

	@Autowired
	RecipeEmbeddingJob embeddingJob;

	@Autowired
	StubChatModel ai;

	@Autowired
	StubEmbeddingModel embedding;

	@Autowired
	Clock clock;

	Long owner;

	String tag;

	@BeforeEach
	void setUp() {
		ai.reset();
		embedding.reset();
		tag = UUID.randomUUID().toString().substring(0, 6).replaceAll("[0-9]", "x");
		owner = newUser("나");
		householdService.create(owner, "우리 집");
	}

	@Test
	void aiPicksOnlyAmongCandidatesThatUseExpiringIngredientsFirst() {
		Long stew = recipe("찌개", "돼지고기", "두부", "대파");
		Long braised = recipe("조림", "두부", "간장");
		Long stirFry = recipe("볶음", "감자", "양파");
		Long unrelated = recipe("연어구이", "연어");
		embeddingJob.embedPending();
		fridge("두부", 1);
		fridge("대파", 10);
		fridge("감자", 10);
		ai.thenReturn("{\"picks\":[{\"id\":" + stew + ",\"reason\":\"두부를 먼저 써요\"},{\"id\":" + unrelated
				+ ",\"reason\":\"없는 후보\"},{\"id\":" + braised + ",\"reason\":\"간단해요\"}]}");

		MvcTestResult result = get();

		assertThat(result).hasStatusOk();
		assertThat(result).bodyJson().extractingPath("$.source").isEqualTo("AI");
		assertThat(result).bodyJson().extractingPath("$.expiring").asArray().containsExactly(tag + "두부");
		// 후보 밖(연어구이)은 빼고, 2개만 골랐으면 점수 순으로 채운다
		assertThat(result).bodyJson().extractingPath("$.items[*].recipeId").asArray()
			.containsExactly(stew.intValue(), braised.intValue(), stirFry.intValue());
		assertThat(result).bodyJson().extractingPath("$.items[0].reason").isEqualTo("두부를 먼저 써요");
		assertThat(result).bodyJson().extractingPath("$.items[0].expiring").asArray().containsExactly(tag + "두부");
		assertThat(result).bodyJson().extractingPath("$.items[0].ingredientCount").asNumber().isEqualTo(3);
		assertThat(result).bodyJson().extractingPath("$.items[0].ownedCount").asNumber().isEqualTo(2);
		String prompt = ai.prompts().getFirst().getContents();
		assertThat(prompt).contains("번호 " + stew).doesNotContain("연어구이");
		// 냉장고 재료로 만든 글을 임베딩해 찾았다
		assertThat(embedding.texts()).anyMatch(t -> t.startsWith("재료: ") && t.contains(tag + "두부"));

		// 냉장고가 그대로면 AI를 다시 부르지 않는다
		assertThat(get()).bodyJson().extractingPath("$.items[0].recipeId").asNumber().isEqualTo(stew.intValue());
		assertThat(ai.prompts()).hasSize(1);
	}

	@Test
	void withoutEmbeddingOrAiFindsByIngredientNamesAndExplainsByRule() {
		Long braised = recipe("조림", "두부", "간장");
		Long soup = recipe("국", "두부", "대파", "물");
		embedding.fail(true);
		ai.thenThrow(new RuntimeException("AI 꺼짐"));
		fridge("두부", 0);
		fridge("대파", 10);

		MvcTestResult result = get();

		assertThat(result).bodyJson().extractingPath("$.source").isEqualTo("RULE");
		// 두부·대파를 다 쓰는 국이 먼저. 물은 늘 있는 재료라 "있음"으로 센다
		assertThat(result).bodyJson().extractingPath("$.items[*].recipeId").asArray()
			.containsExactly(soup.intValue(), braised.intValue());
		assertThat(result).bodyJson().extractingPath("$.items[0].reason").isEqualTo(tag + "두부를 먼저 쓸 수 있어요. 재료가 다 있어요.");
		assertThat(result).bodyJson().extractingPath("$.items[0].ownedCount").asNumber().isEqualTo(3);
		assertThat(result).bodyJson().extractingPath("$.items[1].reason").isEqualTo(tag + "두부를 먼저 쓸 수 있어요. 1개만 더 있으면 돼요.");
	}

	@Test
	void keepsTodaysRecommendationForTheHouseholdToShowOnHome() {
		Long braised = recipe("조림", "두부", "간장");
		ai.thenThrow(new RuntimeException("AI 꺼짐"));
		fridge("두부", 0);
		assertThat(today(owner)).bodyJson().extractingPath("$.items").asArray().isEmpty();

		get();

		// 다시 계산하지 않고(AI를 부르지 않고) 오늘 받은 추천을 준다
		assertThat(today(owner)).bodyJson().extractingPath("$.items[0].recipeId").asNumber().isEqualTo(braised.intValue());
		assertThat(ai.prompts()).hasSize(1);
		// 다른 가구에는 보이지 않는다
		Long stranger = newUser("남");
		householdService.create(stranger, "남의 집");
		assertThat(today(stranger)).bodyJson().extractingPath("$.items").asArray().isEmpty();
	}

	@Test
	void emptyFridgeHasNothingToRecommend() {
		assertThat(get()).bodyJson().extractingPath("$.source").isEqualTo("EMPTY_FRIDGE");
		assertThat(ai.prompts()).isEmpty();
	}

	private Long recipe(String dish, String... ingredients) {
		List<IngredientLine> lines = java.util.Arrays.stream(ingredients)
			.map(name -> {
				String full = name.equals("물") ? name : tag + name;
				return new IngredientLine(null, full + " 1개", full, "1개", BigDecimal.ONE, QuantityUnit.PIECE);
			})
			.toList();
		return recipes.save(Recipe.fromPublicDb("rec-" + tag + dish, tag + dish, "반찬", List.of("만든다."), lines))
			.getId();
	}

	private void fridge(String name, int daysLeft) {
		LocalDate expiresOn = TimeConfig.today(clock).plusDays(daysLeft);
		mvc.post()
			.uri("/api/items")
			.header(HttpHeaders.AUTHORIZATION, bearer(owner))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name":"%s","category":"ETC","quantity":1,"unit":"PIECE","location":"FRIDGE","expiresOn":"%s"}"""
				.formatted(tag + name, expiresOn))
			.exchange();
	}

	private MvcTestResult today(Long userId) {
		return mvc.get().uri("/api/recommendations/today").header(HttpHeaders.AUTHORIZATION, bearer(userId)).exchange();
	}

	private MvcTestResult get() {
		return mvc.get().uri("/api/recommendations").header(HttpHeaders.AUTHORIZATION, bearer(owner)).exchange();
	}

}
