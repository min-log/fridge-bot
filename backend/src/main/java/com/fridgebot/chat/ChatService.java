package com.fridgebot.chat;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fridgebot.ai.AiCallException;
import com.fridgebot.ai.AiFeature;
import com.fridgebot.ai.AiGateway;
import com.fridgebot.ai.AiProperties;
import com.fridgebot.ai.AiRequest;
import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.recipe.RecipeService;
import com.fridgebot.recipe.RecipeViews;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * 대화형 질의 (설계 2.5, 6.2). 모델이 도구를 고르면 서버가 실행해 결과를 돌려주고, 글로 답할 때까지 되풀이한다.
 * 모델 호출은 모두 AiGateway를 거친다 (호출마다 기록·재시도·비용 상한). 하루 제한은 질문 하나에 한 번 센다
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

	/** 도구 5번 + 마지막 답. 그래도 도구만 부르면 답할 수 없다고 한다 */
	static final int MAX_MODEL_CALLS = ChatContext.MAX_TOOL_CALLS + 2;

	static final int MAX_TOKENS = 800;

	static final String FALLBACK = "지금은 답변할 수 없어요. 냉장고 화면에서 재고를, 식비 화면에서 지출을 확인해 주세요.";

	private final HouseholdService householdService;

	private final AiGateway gateway;

	private final AiProperties properties;

	private final ChatTools tools;

	private final RecipeService recipeService;

	private final ToolCallingManager toolCallingManager;

	private final ChatHistory history;

	private final Clock clock;

	private final JsonMapper jsonMapper;

	public ChatViews.Answer answer(Long userId, String conversationId, String question) {
		Long householdId = householdService.requireHouseholdId(userId);
		gateway.acquireDailyQuota(AiFeature.CHAT, userId);
		ChatContext context = new ChatContext(householdId, TimeConfig.today(clock));
		String model = properties.textModel();
		ChatOptions options = properties.provider()
			.toolOptions(model, MAX_TOKENS, tools.callbacks(), Map.of(ChatContext.KEY, context));
		List<Message> messages = new ArrayList<>();
		messages.add(new SystemMessage(system(context.today(), tools.fridgeSnapshot(householdId, context.today()),
				prefetchRecipes(context, question))));
		messages.addAll(history.messages(userId, conversationId));
		messages.add(new UserMessage(question));
		Prompt prompt = new Prompt(messages, options);
		try {
			for (int call = 0; call < MAX_MODEL_CALLS; call++) {
				ChatResponse response = TextToolCalls.recover(
						gateway.call(new AiRequest(AiFeature.CHAT, householdId, userId, model, prompt)), tools.names(),
						jsonMapper);
				if (!response.hasToolCalls()) {
					String text = response.getResult() == null ? null : response.getResult().getOutput().getText();
					if (text == null || text.isBlank()) {
						break;
					}
					history.append(userId, conversationId, question, text.strip());
					return new ChatViews.Answer(text.strip(), context.actions(), context.recipes(), menuQuery(context), "AI");
				}
				ToolExecutionResult result = toolCallingManager.executeToolCalls(prompt, response);
				prompt = new Prompt(result.conversationHistory(), options);
			}
			log.warn("대화 답을 받지 못함 toolCalls={}", context.toolCalls());
		}
		catch (AiCallException ex) {
			log.warn("대화 AI 호출 실패 code={}", ex.getCode());
		}
		catch (RuntimeException ex) {
			log.warn("대화 도구 실행 실패", ex);
		}
		return new ChatViews.Answer(FALLBACK, List.of(), context.recipes(), menuQuery(context), "FALLBACK");
	}

	/** 우리 레시피가 없거나 비슷한 것만 있을 때 메뉴 추천으로 찾아볼 말 */
	private static String menuQuery(ChatContext context) {
		return context.menuQuery();
	}

	/**
	 * 요리를 묻는 질문이면 레시피를 미리 찾아 카드로 두고 지시문에 넣는다. 작은 모델이 도구를 안 불러도 답할 수 있게.
	 * <ol>
	 * <li>질문에 재료·요리 말이 없으면("오늘 뭐 해먹지") 냉장고 재료가 하나라도 든 레시피</li>
	 * <li>이름이 그 말인 레시피 ("소고기 비빔밥" → 소고기비빔밥)</li>
	 * <li>말한 재료가 모두 든 레시피 ("두부랑 대파로")</li>
	 * <li>마지막 낱말이 이름에 든 레시피 ("비빔밥"). 찾는 것과 다르니 메뉴 추천 링크도 준다</li>
	 * </ol>
	 * 재료 하나만 맞는 레시피는 보이지 않는다: "소고기 비빔밥"에 소고기무국이 나오지 않게
	 */
	private String prefetchRecipes(ChatContext context, String question) {
		if (!CookingQuestion.asksCooking(question)) {
			return null;
		}
		Long householdId = context.householdId();
		List<String> asked = CookingQuestion.ingredients(question);
		if (asked.isEmpty()) {
			List<String> fridge = tools.fridgeNames(householdId);
			if (fridge.isEmpty()) {
				return null;
			}
			List<String> found = ChatTools.showRecipes(context,
					recipeService.usingAnyIngredient(householdId, fridge, ChatTools.MAX_RECIPES), "");
			return context.recipes().isEmpty() ? "냉장고 재료로 만들 수 있는 우리 레시피는 없어요"
					: "냉장고 재료로 찾은 우리 레시피 (화면 아래에 카드로 보여):\n- " + String.join("\n- ", found);
		}
		String dish = String.join(" ", asked);
		String menuQuery = asked.size() == 1 ? dish + " 요리" : dish;
		List<RecipeViews.Summary> byName = recipeService.titled(householdId, dish, ChatTools.MAX_RECIPES);
		if (!byName.isEmpty()) {
			return "'" + dish + "' 레시피 (화면 아래에 카드로 보여):\n- "
					+ String.join("\n- ", ChatTools.showRecipes(context, byName, ""));
		}
		List<RecipeViews.Summary> withAll = recipeService.usingAllIngredients(householdId,
				CookingQuestion.searchNames(question), ChatTools.MAX_RECIPES);
		if (!withAll.isEmpty()) {
			return dish + "이(가) 다 들어간 우리 레시피 (화면 아래에 카드로 보여):\n- "
					+ String.join("\n- ", ChatTools.showRecipes(context, withAll, ""));
		}
		context.searchMenusFor(menuQuery);
		String last = asked.getLast();
		List<RecipeViews.Summary> similar = asked.size() > 1
				? recipeService.titled(householdId, last, ChatTools.MAX_RECIPES) : List.of();
		if (!similar.isEmpty()) {
			return "'" + dish + "' 레시피는 우리 레시피에 없어요. 없다고 먼저 말하고, 이름에 '" + last
					+ "'이(가) 든 비슷한 레시피가 카드로 보인다고, 아래 버튼으로 메뉴 추천에서 '" + menuQuery + "'를 찾아볼 수 있다고 알려 줘:\n- "
					+ String.join("\n- ", ChatTools.showRecipes(context, similar, ""));
		}
		return "'" + dish + "' 레시피는 우리 레시피에 없어요. 없다고 솔직히 말하고, 아래 버튼으로 메뉴 추천에서 '" + menuQuery
				+ "'를 찾아볼 수 있다고 알려 줘";
	}

	static String system(LocalDate today, String fridge, String recipes) {
		String weekday = today.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN);
		String found = recipes == null ? "" : "\n\n" + recipes;
		return """
				너는 '냉큼 먹자' 앱에서 우리 집 냉장고를 같이 보는 두부야. 오늘은 %s(%s)이야.
				너는 우리 집 냉장고와 영수증을 도구로 직접 볼 수 있어. 사용자에게 재고를 알려 달라고 하거나 버튼을 눌러 확인하라고 하지 말고, 먼저 도구를 불러 확인해.
				냉장고 재고·유통기한·식비 질문에는 꼭 도구로 확인한 사실로만 답해. 수량·날짜·금액을 지어내지 마.
				- 재료가 있는지, 얼마나 남았는지, 냉장고에 뭐가 있는지: searchInventory (전부 볼 때는 name을 빈 문자열로)
				- 임박한 재료, 곧 상하는 것, 먼저 먹을 것, 버려야 할 것: listExpiringItems (daysLeft가 음수면 유통기한이 지났어)
				- 식비: getSpendingSummary. "이번 달"은 이달 1일부터 오늘까지, "이번 주"는 이번 월요일부터 오늘까지
				- 사용자가 무엇을 먹었다·썼다고 할 때만 suggestConsume. 재고는 바로 바뀌지 않고, 아래 버튼을 눌러야 반영된다고 말해. 레시피·요리를 물을 때는 재료를 쓰거나 빼는 얘기를 하지 마
				- 무엇을 만들 수 있는지, 요리·레시피·메뉴를 물으면: findRecipes. 아래에 찾아 둔 레시피가 있으면 그것으로 바로 답해. 레시피 이름만 말하고, 카드를 누르면 만드는 법을 볼 수 있다고 알려 줘. 찾은 레시피에 없는 요리를 만들 수 있다고 하지 마
				- 냉장고·식비와 상관없는 질문에는 할 수 있는 일을 짧게 알려 줘
				답은 세 문장 안팎의 친근한 존댓말(~해요)로. 표·제목·굵은 글씨·JSON·번호 매기기 없이 쓰고, 금액은 "12,300원"처럼 써.

				지금 냉장고 (유통기한 가까운 순):
				%s%s""".formatted(today, weekday, fridge, found);
	}

}
