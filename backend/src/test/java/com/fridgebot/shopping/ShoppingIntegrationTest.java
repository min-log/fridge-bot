package com.fridgebot.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.fridgebot.household.HouseholdService;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.recipe.IngredientLine;
import com.fridgebot.recipe.Recipe;
import com.fridgebot.recipe.RecipeRepository;
import com.fridgebot.support.IntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 장보기 목록 (설계 2.9, ADR 0026): 레시피에서 담기 → 산 것 체크 → 냉장고에 넣기로 재고 등록·목록에서 빠짐 */
class ShoppingIntegrationTest extends IntegrationTestSupport {

	@Autowired
	HouseholdService householdService;

	@Autowired
	RecipeRepository recipes;

	Long owner;

	String tag;

	@BeforeEach
	void setUp() {
		tag = UUID.randomUUID().toString().substring(0, 8);
		owner = newUser("나");
		householdService.create(owner, "우리 집");
	}

	@Test
	void addsOnlyMissingIngredientsFromARecipeOnce() {
		Long recipeId = recipe();
		// 감자는 냉장고에 있다
		send("POST", "/api/items", owner, """
				{"name":"감자","category":"VEGETABLE","quantity":2,"unit":"PIECE","location":"PANTRY"}""");

		MvcTestResult first = send("POST", "/api/recipes/" + recipeId + "/cook", owner, null);

		assertThat(first).hasStatusOk();
		// 물은 늘 있고, 달걀과 계란은 같은 재료라 먼저 나온 이름으로 한 번만
		assertThat(first).bodyJson().extractingPath("$.added[*].name").asArray().containsExactly("달걀", "양파");
		assertThat(first).bodyJson().extractingPath("$.added[0].amountText").isEqualTo("2개");
		assertThat(first).bodyJson().extractingPath("$.added[0].recipeTitle").isEqualTo("계란감자국" + tag);

		// 다시 눌러도 겹쳐 담지 않는다
		MvcTestResult again = send("POST", "/api/recipes/" + recipeId + "/cook", owner, null);
		assertThat(again).bodyJson().extractingPath("$.added").asArray().isEmpty();
		assertThat(again).bodyJson().extractingPath("$.alreadyInList").asNumber().isEqualTo(2);

		// 레시피 화면은 장보기에 담긴 재료를 알려 준다
		MvcTestResult detail = send("GET", "/api/recipes/" + recipeId, owner, null);
		assertThat(detail).bodyJson().extractingPath("$.ingredients[*].inShoppingList").asArray()
			.containsExactly(false, true, true, false, true);
	}

	@Test
	void checkingOnlyMarksBoughtAndStoringPutsThemInTheFridgeAndOffTheList() {
		Long recipeId = recipe();
		send("POST", "/api/recipes/" + recipeId + "/cook", owner, null);
		String list = body(send("GET", "/api/shopping-items", owner, null));
		int eggId = JsonPath.<List<Integer>>read(list, "$.toBuy[?(@.name == '달걀')].id").getFirst();
		int onionId = JsonPath.<List<Integer>>read(list, "$.toBuy[?(@.name == '양파')].id").getFirst();

		MvcTestResult checked = send("POST", "/api/shopping-items/" + eggId + "/check", owner, "{\"version\":0}");
		send("POST", "/api/shopping-items/" + onionId + "/check", owner, "{\"version\":0}");

		assertThat(checked).hasStatusOk();
		assertThat(checked).bodyJson().extractingPath("$.status").isEqualTo("BOUGHT");
		// 체크만으로는 냉장고에 들어가지 않는다
		assertThat(body(send("GET", "/api/items", owner, null))).doesNotContain("달걀");
		assertThat(send("GET", "/api/shopping-items", owner, null)).bodyJson()
			.extractingPath("$.bought[*].name")
			.asArray()
			.containsExactly("달걀", "양파");

		MvcTestResult stored = send("POST", "/api/shopping-items/store", owner,
				"{\"items\":[{\"id\":" + eggId + ",\"version\":1},{\"id\":" + onionId + ",\"version\":1}]}");

		assertThat(stored).hasStatusOk();
		assertThat(stored).bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("달걀", "양파");
		int eggItemId = JsonPath.read(body(stored), "$.items[0].id");
		// 레시피 양(2개)으로, 재료 목록의 분류(달걀 → 계란류)로 냉장 보관. 양파 1/6개는 1개로
		assertThat(stored).bodyJson().extractingPath("$.items[0].category").isEqualTo("EGG");
		assertThat(stored).bodyJson().extractingPath("$.items[0].location").isEqualTo("FRIDGE");
		assertThat(stored).bodyJson().extractingPath("$.added." + eggItemId).asNumber()
			.satisfies(q -> assertThat(new BigDecimal(q.toString())).isEqualByComparingTo("2"));
		assertThat(stored).bodyJson().extractingPath("$.items[1].quantity").asNumber()
			.satisfies(q -> assertThat(new BigDecimal(q.toString())).isEqualByComparingTo("1"));
		// 넣은 것은 목록에서 빠진다
		String after = body(send("GET", "/api/shopping-items", owner, null));
		assertThat(JsonPath.<List<Object>>read(after, "$.bought")).isEmpty();
		assertThat(JsonPath.<List<String>>read(after, "$.toBuy[*].name")).doesNotContain("달걀", "양파");
	}

	@Test
	void onlyCheckedItemsCanBeStoredAndUncheckingGoesBackToTheList() {
		int id = JsonPath.read(body(send("POST", "/api/shopping-items", owner, "{\"name\":\"두부" + tag + "\"}")),
				"$.id");

		MvcTestResult notChecked = send("POST", "/api/shopping-items/store", owner,
				"{\"items\":[{\"id\":" + id + ",\"version\":0}]}");
		assertThat(notChecked).hasStatus(HttpStatus.CONFLICT);
		assertThat(notChecked).bodyJson().extractingPath("$.code").isEqualTo("SHOPPING_ITEM_NOT_BOUGHT");

		send("POST", "/api/shopping-items/" + id + "/check", owner, "{\"version\":0}");
		MvcTestResult unchecked = send("POST", "/api/shopping-items/" + id + "/uncheck", owner, "{\"version\":1}");
		assertThat(unchecked).bodyJson().extractingPath("$.status").isEqualTo("TODO");

		// 화면이 본 version이 낡았으면 넣지 않는다
		MvcTestResult stale = send("POST", "/api/shopping-items/store", owner,
				"{\"items\":[{\"id\":" + id + ",\"version\":1}]}");
		assertThat(stale).hasStatus(HttpStatus.CONFLICT);
		assertThat(body(send("GET", "/api/items", owner, null))).doesNotContain("두부" + tag);
	}

	@Test
	void storingMergesIntoTheSameItemAlreadyInTheFridge() {
		send("POST", "/api/items", owner, """
				{"name":"우유%s","category":"DAIRY","quantity":1,"unit":"PIECE","location":"FRIDGE"}""".formatted(tag));
		int id = JsonPath.read(body(send("POST", "/api/shopping-items", owner, "{\"name\":\"우유" + tag + "\"}")),
				"$.id");
		send("POST", "/api/shopping-items/" + id + "/check", owner, "{\"version\":0}");

		MvcTestResult stored = send("POST", "/api/shopping-items/store", owner,
				"{\"items\":[{\"id\":" + id + ",\"version\":1}]}");

		// 전에 넣은 우유의 분류·보관 위치를 따라 같은 줄에 합쳐진다
		assertThat(stored).bodyJson().extractingPath("$.items[0].category").isEqualTo("DAIRY");
		assertThat(stored).bodyJson().extractingPath("$.items[0].quantity").asNumber()
			.satisfies(q -> assertThat(new BigDecimal(q.toString())).isEqualByComparingTo("2"));
		List<Object> milk = JsonPath.read(body(send("GET", "/api/items", owner, null)),
				"$[?(@.name == '우유" + tag + "')].id");
		assertThat(milk).hasSize(1);
	}

	@Test
	void addingTheSameNameReturnsTheExistingItemAndOtherHouseholdsCannotTouchIt() {
		int first = JsonPath.read(body(send("POST", "/api/shopping-items", owner, "{\"name\":\"달걀\"}")), "$.id");
		int second = JsonPath.read(body(send("POST", "/api/shopping-items", owner, "{\"name\":\" 계란 \"}")), "$.id");
		assertThat(second).isEqualTo(first);

		Long stranger = newUser("남");
		householdService.create(stranger, "남의 집");
		assertThat(send("POST", "/api/shopping-items/" + first + "/check", stranger, "{\"version\":0}"))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(body(send("GET", "/api/shopping-items", stranger, null))).doesNotContain("달걀");

		assertThat(send("DELETE", "/api/shopping-items/" + first + "?version=0", owner, null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(body(send("GET", "/api/shopping-items", owner, null))).doesNotContain("달걀");
	}

	private Long recipe() {
		return recipes.save(Recipe.fromPublicDb("shop-" + tag, "계란감자국" + tag, "국", List.of("끓인다."),
				List.of(line("감자 1개", "감자", "1개", "1", QuantityUnit.PIECE),
						line("달걀 2개", "달걀", "2개", "2", QuantityUnit.PIECE),
						line("양파 1/6개", "양파", "1/6개", "0.17", QuantityUnit.PIECE),
						line("물 약간", "물", "약간", null, null),
						line("계란 1개", "계란", "1개", "1", QuantityUnit.PIECE))))
			.getId();
	}

	private static IngredientLine line(String raw, String name, String amount, String quantity, QuantityUnit unit) {
		return new IngredientLine(null, raw, name, amount, quantity == null ? null : new BigDecimal(quantity), unit);
	}

	private MvcTestResult send(String method, String uri, Long userId, String json) {
		var request = switch (method) {
			case "GET" -> mvc.get().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.post().uri(uri);
		};
		request.header(HttpHeaders.AUTHORIZATION, bearer(userId));
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
