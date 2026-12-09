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

/** 장보기 목록 (설계 2.9, ADR 0013): 레시피에서 담기 → 체크하면 재고 등록 → 취소하면 재고 삭제 */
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
	void checkingAddsToTheFridgeAndUncheckingRemovesIt() {
		Long recipeId = recipe();
		send("POST", "/api/recipes/" + recipeId + "/cook", owner, null);
		String list = body(send("GET", "/api/shopping-items", owner, null));
		int eggId = JsonPath.<List<Integer>>read(list, "$.toBuy[?(@.name == '달걀')].id").getFirst();
		int version = JsonPath.<List<Integer>>read(list, "$.toBuy[?(@.name == '달걀')].version").getFirst();

		MvcTestResult checked = send("POST", "/api/shopping-items/" + eggId + "/check", owner,
				"{\"version\":" + version + "}");

		assertThat(checked).hasStatusOk();
		assertThat(checked).bodyJson().extractingPath("$.status").isEqualTo("BOUGHT");
		int itemId = JsonPath.read(body(checked), "$.inventoryItemId");
		// 레시피 양(2개)으로, 재료 목록의 분류(달걀 → 계란류)로 냉장 보관
		MvcTestResult item = send("GET", "/api/items/" + itemId, owner, null);
		assertThat(item).bodyJson().extractingPath("$.name").isEqualTo("달걀");
		assertThat(item).bodyJson().extractingPath("$.quantity").asNumber().satisfies(
				q -> assertThat(new BigDecimal(q.toString())).isEqualByComparingTo("2"));
		assertThat(item).bodyJson().extractingPath("$.category").isEqualTo("EGG");
		assertThat(item).bodyJson().extractingPath("$.location").isEqualTo("FRIDGE");
		assertThat(body(send("GET", "/api/shopping-items", owner, null))).contains("\"bought\":[{\"id\":" + eggId);

		int checkedVersion = JsonPath.read(body(checked), "$.version");
		MvcTestResult unchecked = send("POST", "/api/shopping-items/" + eggId + "/uncheck", owner,
				"{\"version\":" + checkedVersion + "}");

		assertThat(unchecked).hasStatusOk();
		assertThat(unchecked).bodyJson().extractingPath("$.status").isEqualTo("TODO");
		assertThat(send("GET", "/api/items/" + itemId, owner, null)).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void boughtItemThatWasAlreadyUsedCannotBeUnchecked() {
		MvcTestResult added = send("POST", "/api/shopping-items", owner, "{\"name\":\"두부" + tag + "\"}");
		assertThat(added).hasStatus(HttpStatus.CREATED);
		int id = JsonPath.read(body(added), "$.id");
		MvcTestResult checked = send("POST", "/api/shopping-items/" + id + "/check", owner,
				"{\"version\":0,\"category\":\"TOFU_BEAN\",\"location\":\"FRIDGE\"}");
		int itemId = JsonPath.read(body(checked), "$.inventoryItemId");
		int itemVersion = JsonPath.read(body(send("GET", "/api/items/" + itemId, owner, null)), "$.version");
		send("POST", "/api/items/" + itemId + "/consume", owner,
				"{\"version\":" + itemVersion + ",\"quantity\":0.5}");

		MvcTestResult unchecked = send("POST", "/api/shopping-items/" + id + "/uncheck", owner,
				"{\"version\":" + JsonPath.read(body(checked), "$.version") + "}");

		assertThat(unchecked).hasStatus(HttpStatus.CONFLICT);
		assertThat(unchecked).bodyJson().extractingPath("$.code").isEqualTo("BOUGHT_ITEM_USED");
		assertThat(send("GET", "/api/items/" + itemId, owner, null)).hasStatusOk();
	}

	@Test
	void checkingDoesNotMergeIntoTheSameItemAlreadyInTheFridge() {
		send("POST", "/api/items", owner, """
				{"name":"우유%s","category":"DAIRY","quantity":1,"unit":"PIECE","location":"FRIDGE"}""".formatted(tag));
		int id = JsonPath.read(body(send("POST", "/api/shopping-items", owner, "{\"name\":\"우유" + tag + "\"}")),
				"$.id");

		MvcTestResult checked = send("POST", "/api/shopping-items/" + id + "/check", owner, "{\"version\":0}");
		int version = JsonPath.read(body(checked), "$.version");
		send("POST", "/api/shopping-items/" + id + "/uncheck", owner, "{\"version\":" + version + "}");

		// 원래 있던 우유는 그대로 남는다 (같은 줄로 합쳐졌다면 같이 지워졌을 것)
		String items = body(send("GET", "/api/items", owner, null));
		List<Object> milk = JsonPath.read(items, "$[?(@.name == '우유" + tag + "')].quantity");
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
