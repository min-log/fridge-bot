package com.fridgebot.chat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.chat.model.ToolContext;

/**
 * 대화 요청 한 번의 도구 실행 정보. 모델에는 보내지 않고 {@link ToolContext}로 도구에만 넘긴다.
 * 가구는 모델이 정하지 못하고 서버가 넣는다 (ADR 0006, 설계 6.2)
 */
final class ChatContext {

	static final String KEY = "chat";

	/** 한 요청에서 도구를 부를 수 있는 횟수 (설계 6.2) */
	static final int MAX_TOOL_CALLS = 5;

	private final Long householdId;

	private final LocalDate today;

	private final List<ChatViews.Action> actions = new ArrayList<>();

	private List<ChatViews.RecipeCard> recipes = List.of();

	private String menuQuery;

	private int toolCalls;

	ChatContext(Long householdId, LocalDate today) {
		this.householdId = householdId;
		this.today = today;
	}

	static ChatContext from(ToolContext toolContext) {
		if (toolContext == null || !(toolContext.getContext().get(KEY) instanceof ChatContext context)) {
			throw new IllegalStateException("대화 정보가 없어요");
		}
		return context;
	}

	Long householdId() {
		return householdId;
	}

	LocalDate today() {
		return today;
	}

	/** 도구를 한 번 부른다. 한도를 넘으면 실행하지 않고 모델에 그렇게 알린다 */
	synchronized void countToolCall() {
		toolCalls++;
		if (toolCalls > MAX_TOOL_CALLS) {
			throw new IllegalStateException("도구는 한 번에 " + MAX_TOOL_CALLS + "번까지만 쓸 수 있어요. 지금까지 확인한 것으로 답해 주세요.");
		}
	}

	synchronized int toolCalls() {
		return toolCalls;
	}

	/** 같은 재료의 제안은 마지막 것만 남긴다 */
	synchronized void suggest(ChatViews.Action action) {
		actions.removeIf(a -> a.itemId().equals(action.itemId()));
		actions.add(action);
	}

	/** 화면에 카드로 보여 줄 레시피. 마지막으로 찾은 것만 */
	synchronized void showRecipes(List<ChatViews.RecipeCard> found) {
		recipes = List.copyOf(found);
	}

	/** 요리를 물었을 때 메뉴 추천에 넘길 말. 메뉴 찾기 질문의 길이 제한(50자)에 맞춘다 */
	synchronized void searchMenusFor(String query) {
		menuQuery = query.length() > 50 ? query.substring(0, 50).strip() : query;
	}

	synchronized String menuQuery() {
		return menuQuery;
	}

	synchronized List<ChatViews.RecipeCard> recipes() {
		return recipes;
	}

	synchronized List<ChatViews.Action> actions() {
		return List.copyOf(actions);
	}

}
