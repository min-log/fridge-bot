package com.fridgebot.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.menu.NaverSearch.SearchResult;
import com.fridgebot.recipe.Recipe;
import com.fridgebot.recipe.RecipeRepository;
import com.fridgebot.support.IntegrationTestSupport;
import com.fridgebot.support.StubChatModel;
import com.fridgebot.support.StubNaverSearch;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 네이버는 {@link StubNaverSearch}, AI는 {@link StubChatModel}이 답한다.
 * 레시피는 공용이라 테스트마다 이름에 다른 꼬리표를 붙여 다른 테스트와 섞이지 않게 한다.
 */
class MenuIntegrationTest extends IntegrationTestSupport {

	@Autowired
	StubNaverSearch naver;

	@Autowired
	StubChatModel ai;

	@Autowired
	HouseholdService householdService;

	@Autowired
	RecipeRepository recipes;

	@Autowired
	StringRedisTemplate redis;

	@Autowired
	NaverQuota quota;

	@Autowired
	Clock clock;

	Long owner;

	String tag;

	@BeforeEach
	void setUp() {
		naver.reset();
		ai.reset();
		tag = UUID.randomUUID().toString().substring(0, 8);
		owner = newUser("나");
		householdService.create(owner, "우리 집");
	}

	@Test
	void findsMenusFromSearchMatchesOurRecipesAndCachesTheQuestion() {
		String inDb = "월남쌈" + tag;
		String newMenu = "밀푀유나베" + tag;
		Long recipeId = recipes.save(Recipe.fromPublicDb("menu-" + tag, inDb, "반찬", List.of("채소를 썬다."), List.of()))
			.getId();
		naver.thenReturn(List.of(result("집들이 음식 " + newMenu + " 추천", "손님상에 " + inDb + "도 좋아요")));
		ai.thenReturn("{\"menus\":[\"" + newMenu + "\",\"" + inDb + "\",\"랍스터" + tag + "\",\"" + newMenu + "\"]}");

		MvcTestResult first = post("/api/menus/search", "{\"question\":\"집들이  음식" + tag + "\"}");

		assertThat(first).hasStatusOk();
		assertThat(first).bodyJson().extractingPath("$.menus[*].name").asArray().containsExactly(newMenu, inDb);
		assertThat(first).bodyJson().extractingPath("$.menus[0].recipeId").isNull();
		assertThat(first).bodyJson().extractingPath("$.menus[1].recipeId").asNumber().isEqualTo(recipeId.intValue());
		assertThat(first).bodyJson().extractingPath("$.links[0].url").isEqualTo("https://blog.example/1");
		assertThat(naver.queries()).containsExactly("집들이 음식" + tag);

		// 같은 질문(띄어쓰기만 다름)은 검색·AI 없이
		MvcTestResult again = post("/api/menus/search", "{\"question\":\"집들이음식" + tag + "\"}");
		assertThat(again).bodyJson().extractingPath("$.menus[*].name").asArray().containsExactly(newMenu, inDb);
		assertThat(naver.queries()).hasSize(1);
		assertThat(ai.prompts()).hasSize(1);
	}

	@Test
	void whenAiFailsShowsSearchLinksAndDoesNotCache() {
		naver.thenReturn(List.of(result("크리스마스 요리", "파티 음식"))).thenReturn(List.of(result("크리스마스 요리", "")));
		ai.thenReturn("이건 JSON이 아님");

		MvcTestResult result = post("/api/menus/search", "{\"question\":\"크리스마스 요리" + tag + "\"}");

		assertThat(result).hasStatusOk();
		assertThat(result).bodyJson().extractingPath("$.menus").asArray().isEmpty();
		assertThat(result).bodyJson().extractingPath("$.links[0].title").isEqualTo("크리스마스 요리");
		post("/api/menus/search", "{\"question\":\"크리스마스 요리" + tag + "\"}");
		assertThat(naver.queries()).as("실패한 결과는 캐시하지 않는다").hasSize(2);
	}

	@Test
	void whenAiPicksNothingFillsWithOurRecipesNamedInSearchResults() {
		String dish = "감자국" + tag;
		Long recipeId = recipes.save(Recipe.fromPublicDb("menu-" + tag, dish, "국", List.of("끓인다."), List.of())).getId();
		naver.thenReturn(List.of(result("매콤 계란" + dish + " 레시피 | 요리초보도 쉽게", "칼칼해요")));
		ai.thenReturn("{\"menus\":[\"요리초보도 쉽게 만드는 칼칼한 감자국 레시피\"]}");

		MvcTestResult result = post("/api/menus/search", "{\"question\":\"초보도 간단한 요리" + tag + "\"}");

		assertThat(result).bodyJson().extractingPath("$.menus[*].name").asArray().containsExactly(dish);
		assertThat(result).bodyJson().extractingPath("$.menus[0].recipeId").asNumber().isEqualTo(recipeId.intValue());
	}

	@Test
	void naverUnavailableIs503() {
		naver.thenUnavailable("NAVER_NOT_CONFIGURED");

		assertThat(post("/api/menus/search", "{\"question\":\"초보 요리" + tag + "\"}"))
			.hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("MENU_SEARCH_UNAVAILABLE");
		assertThat(post("/api/menus/search", "{\"question\":\"a\"}")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void closesMenuSearchForTheDayOnceTheNaverLimitIsUsed() {
		String key = NaverQuota.PREFIX + TimeConfig.today(clock).format(DateTimeFormatter.BASIC_ISO_DATE);
		String dish = "고추장불고기" + tag;
		Long recipeId = recipes.save(Recipe.fromPublicDb("menu-" + tag, dish, "반찬", List.of("볶는다."), List.of()))
			.getId();
		assertThat(get("/api/menus/status")).bodyJson().extractingPath("$.available").isEqualTo(true);
		try {
			redis.opsForValue().set(key, String.valueOf(quota.dailyLimit()));

			assertThat(get("/api/menus/status")).bodyJson().isLenientlyEqualTo("""
					{"available":false,"reason":"DAILY_LIMIT"}""");
			MvcTestResult search = post("/api/menus/search", "{\"question\":\"주말 요리" + tag + "\"}");
			assertThat(search).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
				.bodyJson()
				.extractingPath("$.code")
				.isEqualTo("MENU_SEARCH_DAILY_LIMIT");
			assertThat(post("/api/menus/resolve", "{\"menuName\":\"없는요리" + tag + "\"}"))
				.hasStatus(HttpStatus.TOO_MANY_REQUESTS);
			assertThat(naver.queries()).as("네이버를 부르지 않는다").isEmpty();
			assertThat(ai.prompts()).as("AI도 부르지 않는다").isEmpty();
			// 우리 레시피가 있는 메뉴는 검색 없이 연다
			assertThat(post("/api/menus/resolve", "{\"menuName\":\"" + dish + "\"}")).bodyJson()
				.extractingPath("$.recipeId")
				.asNumber()
				.isEqualTo(recipeId.intValue());
		}
		finally {
			redis.delete(key);
		}
	}

	@Test
	void resolveUsesOurRecipeFirst() {
		Long recipeId = recipes.save(Recipe.fromPublicDb("menu-" + tag, "돼지고기김치찌개" + tag, "국", List.of("끓인다."),
				List.of()))
			.getId();

		// 메뉴 이름이 레시피 이름에 들어 있으면 같은 메뉴로 본다
		MvcTestResult resolved = post("/api/menus/resolve", "{\"menuName\":\"김치찌개" + tag + "\"}");

		assertThat(resolved).bodyJson().extractingPath("$.recipeId").asNumber().isEqualTo(recipeId.intValue());
		assertThat(resolved).bodyJson().extractingPath("$.generated").isEqualTo(false);
		assertThat(naver.queries()).isEmpty();
		assertThat(ai.prompts()).isEmpty();
	}

	@Test
	void generatesSavesAndReusesARecipeThatPassesTheRules() throws Exception {
		String menu = "제육볶음" + tag;
		naver.thenReturn(List.of(result(menu + " 황금레시피", "고추장 양념에 볶아요")));
		ai.thenReturn("""
				{"title":"초간단 %s","ingredients":[{"name":"돼지고기 앞다리살","amount":"300g"},{"name":"고추장","amount":"2큰술"}],
				 "steps":["1. 고기에 양념을 버무려요.","2. 팬에 넣고 센 불에 볶아요.","3. 고기에 양념을 버무려요."]}""".formatted(menu));

		MvcTestResult resolved = post("/api/menus/resolve", "{\"menuName\":\"" + menu + "\"}");

		assertThat(resolved).hasStatusOk();
		assertThat(resolved).bodyJson().extractingPath("$.generated").isEqualTo(true);
		int recipeId = JsonPath.read(resolved.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
				"$.recipeId");
		assertThat(naver.queries()).containsExactly(menu + " 레시피");

		MvcTestResult detail = get("/api/recipes/" + recipeId);
		assertThat(detail).bodyJson().extractingPath("$.title").as("고른 메뉴 이름으로 저장").isEqualTo(menu);
		assertThat(detail).bodyJson().extractingPath("$.source").isEqualTo("GENERATED");
		assertThat(detail).bodyJson().extractingPath("$.sourceUrls[0]").isEqualTo("https://blog.example/1");
		assertThat(detail).bodyJson().extractingPath("$.ingredients[0].amountText").isEqualTo("300g");
		assertThat(detail).bodyJson().extractingPath("$.steps").asArray()
			.as("번호를 떼고 되풀이한 단계는 뺀다")
			.containsExactly("고기에 양념을 버무려요.", "팬에 넣고 센 불에 볶아요.");

		// 다음부터는 DB에서 바로
		MvcTestResult again = post("/api/menus/resolve", "{\"menuName\":\"" + menu + "\"}");
		assertThat(again).bodyJson().extractingPath("$.recipeId").asNumber().isEqualTo(recipeId);
		assertThat(again).bodyJson().extractingPath("$.generated").isEqualTo(false);
		assertThat(ai.prompts()).hasSize(1);

		// "별로였어요"로 숨기면 다시 만들지 않고 링크만
		assertThat(post("/api/recipes/" + recipeId + "/report", "")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(get("/api/recipes/" + recipeId)).hasStatus(HttpStatus.NOT_FOUND);
		naver.thenReturn(List.of(result(menu + " 황금레시피", "")));
		MvcTestResult hidden = post("/api/menus/resolve", "{\"menuName\":\"" + menu + "\"}");
		assertThat(hidden).bodyJson().extractingPath("$.recipeId").isNull();
		assertThat(hidden).bodyJson().extractingPath("$.links[0].url").isEqualTo("https://blog.example/1");
		assertThat(ai.prompts()).hasSize(1);
	}

	@Test
	void recipeThatBreaksTheRulesIsNotSaved() {
		String menu = "새우회" + tag;
		naver.thenReturn(List.of(result(menu, "")));
		ai.thenReturn("""
				{"title":"%s","ingredients":[{"name":"생새우","amount":"10마리"}],"steps":["껍질을 벗긴다.","접시에 담는다."]}"""
			.formatted(menu));

		MvcTestResult resolved = post("/api/menus/resolve", "{\"menuName\":\"" + menu + "\"}");

		assertThat(resolved).bodyJson().extractingPath("$.recipeId").isNull();
		assertThat(resolved).bodyJson().extractingPath("$.links").asArray().hasSize(1);
		assertThat(recipes.findBySourceAndExternalId(com.fridgebot.recipe.RecipeSource.GENERATED, menu)).isEmpty();
	}

	@Test
	void publicRecipesCannotBeReported() {
		Long recipeId = recipes.save(Recipe.fromPublicDb("menu-" + tag, "두부조림" + tag, "반찬", List.of("굽는다."), List.of()))
			.getId();

		assertThat(post("/api/recipes/" + recipeId + "/report", "")).hasStatus(HttpStatus.CONFLICT);
	}

	static SearchResult result(String title, String description) {
		return new SearchResult(title, description, "https://blog.example/1");
	}

	MvcTestResult post(String uri, String body) {
		return mvc.post()
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, bearer(owner))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	MvcTestResult get(String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(owner)).exchange();
	}

}
