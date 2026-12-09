package com.fridgebot.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.receipt.Receipt;
import com.fridgebot.recipe.IngredientLine;
import com.fridgebot.recipe.Recipe;
import com.fridgebot.recipe.RecipeRepository;
import com.fridgebot.receipt.ReceiptLine;
import com.fridgebot.receipt.ReceiptRepository;
import com.fridgebot.support.IntegrationTestSupport;
import com.fridgebot.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 대화형 질의 (설계 2.5): 모델(가짜)이 도구를 고르면 서버가 실행해 돌려준다.
 * 도구는 요청한 사람의 가구만 보고, 재고를 바꾸지 않고 제안만 만든다
 */
class ChatIntegrationTest extends IntegrationTestSupport {

	@Autowired
	HouseholdService householdService;

	@Autowired
	ReceiptRepository receipts;

	@Autowired
	StubChatModel ai;

	@Autowired
	RecipeRepository recipes;

	@Autowired
	Clock clock;

	Long owner;

	Long neighbor;

	String conversation;

	/** 공개 레시피는 테스트끼리 같이 쓰므로 이름을 겹치지 않게. 재료 이름은 한글만 남기고 맞추므로 한글로 */
	String tag;

	private static final String SYLLABLES = "가나다라마바사아자차카타파하";

	@BeforeEach
	void setUp() {
		ai.reset();
		owner = newUser("나");
		householdService.create(owner, "우리 집");
		neighbor = newUser("옆집");
		householdService.create(neighbor, "옆집");
		conversation = UUID.randomUUID().toString();
		java.util.Random random = new java.util.Random();
		tag = random.ints(4, 0, SYLLABLES.length())
			.mapToObj(i -> String.valueOf(SYLLABLES.charAt(i)))
			.collect(java.util.stream.Collectors.joining());
	}

	@Test
	void runsTheToolTheModelChoseAndAnswersWithItsResult() throws Exception {
		item(owner, "계란", 6, 2);
		ai.thenCallTool("searchInventory", "{\"name\":\"달걀\"}").thenReturn("계란이 6개 있어요. 이틀 안에 드세요.");

		MvcTestResult result = chat(owner, "달걀 남았어?");

		assertThat(result).hasStatusOk();
		assertThat(result).bodyJson().extractingPath("$.text").isEqualTo("계란이 6개 있어요. 이틀 안에 드세요.");
		assertThat(result).bodyJson().extractingPath("$.menuQuery").isNull();
		assertThat(result).bodyJson().extractingPath("$.source").isEqualTo("AI");
		assertThat(ai.prompts()).hasSize(2);
		// 달걀=계란으로 찾았고, 모델에는 남은 양·위치·남은 날을 준다
		assertThat(ai.toolResults()).singleElement()
			.asString()
			.contains("\"name\":\"계란\"", "\"quantity\":\"6개\"", "\"location\":\"냉장\"", "\"daysLeft\":2");
	}

	@Test
	void toolsNeverSeeAnotherHouseholdsItems() throws Exception {
		item(owner, "우리두부", 1, 0);
		item(neighbor, "옆집우유", 1, 0);
		item(neighbor, "옆집두부", 1, 1);
		ai.thenCallTool("searchInventory", "{\"name\":\"\"}")
			.thenCallTool("listExpiringItems", "{\"days\":3}")
			.thenCallTool("searchInventory", "{\"name\":\"두부\"}")
			.thenReturn("두부가 오늘까지예요.");

		assertThat(chat(owner, "냉장고에 뭐 있어?")).hasStatusOk();

		List<String> results = ai.toolResults();
		assertThat(results).hasSize(3).allSatisfy(r -> assertThat(r).doesNotContain("옆집"));
		assertThat(results).allSatisfy(r -> assertThat(r).contains("우리두부"));
	}

	@Test
	void consumeIsOnlySuggestedUntilTheUserConfirms() throws Exception {
		Long eggs = item(owner, "계란", 10, 5);
		ai.thenCallTool("suggestConsume", "{\"itemName\":\"계란\",\"quantity\":2}").thenReturn("아래 버튼을 누르면 2개를 뺄게요.");

		MvcTestResult result = chat(owner, "계란 2개 먹었어");

		assertThat(result).bodyJson().extractingPath("$.actions[0].type").isEqualTo("CONSUME");
		assertThat(result).bodyJson().extractingPath("$.actions[0].itemId").asNumber().isEqualTo(eggs.intValue());
		assertThat(result).bodyJson().extractingPath("$.actions[0].amount").asNumber().isEqualTo(2);
		assertThat(result).bodyJson().extractingPath("$.actions[0].unit").isEqualTo("PIECE");
		// 재고는 그대로
		assertThat(mvc.get().uri("/api/items/" + eggs).header(HttpHeaders.AUTHORIZATION, bearer(owner)).exchange())
			.bodyJson()
			.extractingPath("$.quantity")
			.asNumber()
			.satisfies(n -> assertThat(new BigDecimal(n.toString())).isEqualByComparingTo("10"));
	}

	@Test
	void sumsOnlyConfirmedReceiptsOfMyHouseholdAndRejectsRangesOverAYear() {
		LocalDate today = TimeConfig.today(clock);
		receipt(owner, today, "12300", ItemCategory.MEAT);
		receipt(neighbor, today, "99000", ItemCategory.MEAT);
		ai.thenCallTool("getSpendingSummary", "{\"from\":\"%s\",\"to\":\"%s\"}".formatted(today.minusYears(2), today))
			.thenCallTool("getSpendingSummary", "{\"from\":\"%s\",\"to\":\"%s\"}".formatted(today.withDayOfMonth(1), today))
			.thenReturn("이번 달 12,300원 썼어요.");

		assertThat(chat(owner, "이번 달 식비 얼마야?")).bodyJson().extractingPath("$.source").isEqualTo("AI");

		List<String> results = ai.toolResults();
		// 도구 오류는 모델에 글로 돌려주고 대화를 이어 간다
		assertThat(results.get(0)).contains("1년까지만");
		assertThat(results.get(1)).contains("\"receiptCount\":1", "\"total\":12300", "\"category\":\"고기\"")
			.doesNotContain("99000");
	}

	@Test
	void stopsRunningToolsAfterFiveCallsAndFallsBackWhenTheModelNeverAnswers() {
		for (int i = 0; i < ChatService.MAX_MODEL_CALLS; i++) {
			ai.thenCallTool("listExpiringItems", "{\"days\":1}");
		}

		MvcTestResult result = chat(owner, "버릴 거 있어?");

		assertThat(result).bodyJson().extractingPath("$.source").isEqualTo("FALLBACK");
		assertThat(result).bodyJson().extractingPath("$.text").isEqualTo(ChatService.FALLBACK);
		assertThat(ai.prompts()).hasSize(ChatService.MAX_MODEL_CALLS);
		assertThat(ai.toolResults().get(ChatContext.MAX_TOOL_CALLS)).contains("5번까지만");
	}

	@Test
	void fallsBackWhenTheAiFails() {
		ai.thenThrow(new RuntimeException("AI 꺼짐"));

		MvcTestResult result = chat(owner, "계란 있어?");

		assertThat(result).hasStatusOk();
		assertThat(result).bodyJson().extractingPath("$.source").isEqualTo("FALLBACK");
	}

	@Test
	void remembersEarlierTurnsOfTheSameConversationForTheSameUserOnly() {
		ai.thenReturn("네, 무엇이든 물어보세요.").thenReturn("두 번째 답").thenReturn("다른 사람 답");

		chat(owner, "안녕 두부야");
		chat(owner, "아까 뭐라고 했지?");
		assertThat(ai.prompts().get(1).getContents()).contains("안녕 두부야", "네, 무엇이든 물어보세요.");

		// 같은 대화 ID를 알아도 다른 사람은 앞 내용을 못 본다
		chat(neighbor, "아까 뭐라고 했지?");
		assertThat(ai.prompts().get(2).getContents()).doesNotContain("안녕 두부야");
		assertThat(ai.prompts().get(2).getInstructions()).noneMatch(m -> m instanceof ToolResponseMessage);
	}

	@Test
	void findsRecipesForAnIngredientEvenWhenTheModelCallsNoTool() throws Exception {
		Long shake = recipe(tag + "바나나우유", tag + "바나나", tag + "우유");
		recipe(tag + "된장국", tag + "된장", tag + "두부");
		item(owner, tag + "우유", 1, 3);
		ai.thenReturn("바나나우유를 만들 수 있어요.");

		MvcTestResult result = chat(owner, tag + "바나나로 만들수있는것");

		assertThat(result).bodyJson().extractingPath("$.recipes").asArray().hasSize(1);
		assertThat(result).bodyJson().extractingPath("$.recipes[0].recipeId").asNumber().isEqualTo(shake.intValue());
		assertThat(result).bodyJson().extractingPath("$.recipes[0].ownedCount").asNumber().isEqualTo(1);
		assertThat(result).bodyJson().extractingPath("$.menuQuery").isNull();
		// 작은 모델도 답할 수 있게 찾은 레시피와 지금 냉장고를 지시문에 넣는다
		assertThat(ai.prompts().getFirst().getContents()).contains(tag + "바나나우유", "재료 2개 중 1개", tag + "우유 1개, 냉장");
	}

	@Test
	void saysThereIsNoRecipeInsteadOfMakingOneUp() throws Exception {
		recipe(tag + "된장국", tag + "된장", tag + "두부");
		ai.thenReturn("바나나가 들어간 레시피는 아직 없어요.");

		MvcTestResult result = chat(owner, tag + "바나나로 뭐 해먹지?");

		assertThat(result).bodyJson().extractingPath("$.recipes").asArray().isEmpty();
		assertThat(ai.prompts().getFirst().getContents()).contains("'" + tag + "바나나' 레시피는 우리 레시피에 없어요");
		// 네이버 검색은 하지 않고, 사용자가 누르면 메뉴 추천에서 찾도록 검색어만 준다
		assertThat(result).bodyJson().extractingPath("$.menuQuery").isEqualTo(tag + "바나나 요리");
	}

	@Test
	void findsADishByNameAndNeverShowsRecipesThatOnlyShareOneWord() throws Exception {
		Long exact = recipe(tag + "소고기비빔밥", tag + "소고기", tag + "밥");
		recipe(tag + "소고기무국", tag + "소고기", tag + "무");
		ai.thenReturn("소고기비빔밥 레시피가 있어요.").thenReturn("없어요.");

		MvcTestResult byName = chat(owner, tag + "소고기 비빔밥 만들기");

		assertThat(byName).bodyJson().extractingPath("$.recipes[*].recipeId").asArray().containsExactly(exact.intValue());
		assertThat(byName).bodyJson().extractingPath("$.menuQuery").isNull();

		// 이름이 맞는 레시피가 없으면 소고기만 같은 레시피(소고기무국)는 보이지 않고, 메뉴 추천에서 찾아보게 한다
		MvcTestResult missing = chat(owner, tag + "소고기 " + tag + "짜장 만들기");

		assertThat(missing).bodyJson().extractingPath("$.recipes").asArray().isEmpty();
		assertThat(missing).bodyJson().extractingPath("$.menuQuery").isEqualTo(tag + "소고기 " + tag + "짜장");
	}

	@Test
	void showsSimilarDishesAndTheMenuLinkWhenTheExactDishIsMissing() throws Exception {
		Long similar = recipe(tag + "비빔밥", tag + "밥", tag + "고추장");
		recipe(tag + "소고기무국", tag + "소고기", tag + "무");
		ai.thenReturn("소고기 비빔밥은 없지만 비빔밥이 있어요.");

		MvcTestResult result = chat(owner, tag + "소고기 " + tag + "비빔밥 만들기");

		assertThat(result).bodyJson().extractingPath("$.recipes[*].recipeId").asArray().containsExactly(similar.intValue());
		assertThat(result).bodyJson().extractingPath("$.menuQuery").isEqualTo(tag + "소고기 " + tag + "비빔밥");
		assertThat(ai.prompts().getFirst().getContents()).contains("레시피는 우리 레시피에 없어요. 없다고 먼저 말하고");
	}

	@Test
	void ingredientQuestionsShowOnlyRecipesWithEveryNamedIngredient() throws Exception {
		Long both = recipe(tag + "두부전골", tag + "두부", tag + "대파", tag + "버섯");
		recipe(tag + "두부부침", tag + "두부", tag + "부침가루");
		ai.thenReturn("두부전골 어때요?");

		MvcTestResult result = chat(owner, tag + "두부랑 " + tag + "대파로 뭐 해먹지?");

		assertThat(result).bodyJson().extractingPath("$.recipes[*].recipeId").asArray().containsExactly(both.intValue());
		assertThat(result).bodyJson().extractingPath("$.menuQuery").isNull();
	}

	@Test
	void findRecipesToolShowsRecipeCardsAndTheFridgeSnapshotHidesOtherHouseholds() throws Exception {
		Long stew = recipe(tag + "두부찌개", tag + "두부", tag + "대파");
		item(owner, tag + "두부", 1, 1);
		item(neighbor, "옆집우유", 1, 0);
		ai.thenCallTool("findRecipes", "{\"ingredients\":\"%s두부, %s대파\"}".formatted(tag, tag))
			.thenReturn("두부찌개 어때요?");

		MvcTestResult result = chat(owner, "저녁 뭐가 좋을까");

		assertThat(result).bodyJson().extractingPath("$.recipes[0].recipeId").asNumber().isEqualTo(stew.intValue());
		assertThat(ai.toolResults()).singleElement().asString().contains(tag + "두부찌개", "재료 2개 중 1개");
		assertThat(ai.prompts().getFirst().getContents()).contains(tag + "두부 1개").doesNotContain("옆집");
	}

	@Test
	void rejectsABadConversationId() {
		MvcTestResult result = mvc.post()
			.uri("/api/chat")
			.header(HttpHeaders.AUTHORIZATION, bearer(owner))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"conversationId\":\"../x\",\"message\":\"계란\"}")
			.exchange();
		assertThat(result).hasStatus(400);
		assertThat(ai.prompts()).isEmpty();
	}

	private MvcTestResult chat(Long userId, String message) {
		return mvc.post()
			.uri("/api/chat")
			.header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"conversationId\":\"%s\",\"message\":\"%s\"}".formatted(conversation, message))
			.exchange();
	}

	private Long item(Long userId, String name, int quantity, int daysLeft) throws Exception {
		LocalDate expiresOn = TimeConfig.today(clock).plusDays(daysLeft);
		MvcTestResult result = mvc.post()
			.uri("/api/items")
			.header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name":"%s","category":"ETC","quantity":%d,"unit":"PIECE","location":"FRIDGE","expiresOn":"%s"}"""
				.formatted(name, quantity, expiresOn))
			.exchange();
		assertThat(result).hasStatus(201);
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id"))
			.longValue();
	}

	private Long recipe(String title, String... ingredients) {
		List<IngredientLine> lines = Arrays.stream(ingredients)
			.map(name -> new IngredientLine(null, name + " 1개", name, "1개", BigDecimal.ONE, QuantityUnit.PIECE))
			.toList();
		return recipes.save(Recipe.fromPublicDb("chat-" + title, title, "반찬", List.of("만든다."), lines)).getId();
	}

	private static String sha256() {
		return (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
	}

	private void receipt(Long userId, LocalDate purchasedOn, String amount, ItemCategory category) {
		Long householdId = householdService.requireHouseholdId(userId);
		Receipt receipt = new Receipt(householdId, userId, "receipts/test.jpg", sha256());
		receipt.startParsing();
		BigDecimal value = new BigDecimal(amount);
		receipt.parsed("동네마트", purchasedOn, value,
				List.of(new ReceiptLine("고기", "고기", category, BigDecimal.ONE, QuantityUnit.PIECE, null, value, false)));
		receipt = receipts.saveAndFlush(receipt);
		receipt.confirm(receipt.getVersion(), userId, clock.instant(), purchasedOn);
		receipts.saveAndFlush(receipt);
	}

}
