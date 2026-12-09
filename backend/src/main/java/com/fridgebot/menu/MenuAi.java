package com.fridgebot.menu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import com.fridgebot.ai.AiCallException;
import com.fridgebot.ai.AiFeature;
import com.fridgebot.ai.AiGateway;
import com.fridgebot.ai.AiProperties;
import com.fridgebot.ai.AiRequest;
import com.fridgebot.menu.NaverSearch.SearchResult;
import com.fridgebot.recipe.RecipeDraft;
import com.fridgebot.recipe.RecipeNames;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 메뉴 찾기의 두 AI 호출 (설계 2.8, ADR 0012): 검색 결과에서 메뉴 이름 뽑기, 검색 요약을 참고해 레시피 쓰기.
 * 실패하면 비어 있는 결과를 돌려주고, 부르는 쪽이 검색 링크만 보여 준다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MenuAi {

	static final int MAX_MENUS = 5;

	static final int MAX_MENU_NAME = 15;

	/** 요리 이름에 들어가면 블로그 제목·꾸밈말로 보는 말 */
	static final List<String> NOT_DISH_WORDS = List.of("레시피", "추천", "만드는", "만들기", "초보", "쉽게", "쉬운", "간단", "초간단", "황금",
			"걱정", "메뉴", "음식", "방법", "준비", "상차림", "모음", "베스트", "꿀팁", "완성");

	/** 요리 이름은 띄어쓰기로 세 덩어리까지 (예: 돼지고기 김치 찌개) */
	static final int MAX_MENU_WORDS = 3;

	static final String MENU_PROMPT = """
			너는 요리 메뉴 이름을 고르는 도우미다. 사용자의 질문과 네이버 블로그 검색 결과(제목·요약)를 받는다.
			검색 결과에 적힌 요리 중 질문에 맞는 것을 3~5개 골라 요리 이름만 쓴다.
			- 검색 결과에 실제로 적힌 요리만 쓴다.
			- 블로그 제목 전체를 쓰지 말고, 제목 속의 요리 이름 부분만 짧게 쓴다.
			  제목이 "요리 초보도 쉽게 만드는 OO"이면 "OO"만 쓴다.
			- "초간단", "황금레시피", "추천", "반찬"처럼 요리 이름이 아닌 말은 빼고 쓴다.
			- 같은 요리는 한 번만 쓴다.
			""";

	static final String RECIPE_PROMPT = """
			너는 가정 요리 레시피를 정리하는 도우미다. 메뉴 이름과 네이버 블로그 검색 결과(제목·요약)를 받는다.
			검색 결과를 참고하되 문장을 그대로 옮기지 말고 2인분 레시피를 새로 쓴다.
			- title: 메뉴 이름. 꾸밈말 없이.
			- ingredients: 재료마다 name(재료 이름)과 amount(양. 예: 200g, 1큰술, 2개, 약간)를 나눠 쓴다.
			- steps: 친구에게 알려 주듯 부드러운 말투(~해요, ~주세요)로 쓴다. 한 단계에 한 가지 일, 4~8단계.
			  번호는 붙이지 않고, 같은 단계를 되풀이하지 않는다.
			  예: "오징어는 한입 크기로 썰어 주세요.", "달군 팬에 기름을 두르고 반죽을 얇게 펴서 앞뒤로 노릇하게 부쳐요."
			- 고기·해산물·달걀은 충분히 익히는 단계를 꼭 넣는다.
			""";

	static final int MENU_MAX_TOKENS = 300;

	static final int RECIPE_MAX_TOKENS = 2_000;

	private final AiGateway gateway;

	private final AiProperties properties;

	private final JsonMapper jsonMapper;

	/**
	 * 질문에 맞는 메뉴 이름. 검색 결과에 근거가 없는 이름, 너무 긴 이름, 겹치는 이름은 뺀다.
	 * AI 호출·응답이 실패하면 빈 목록
	 */
	public List<String> menus(Long householdId, Long userId, String question, List<SearchResult> results,
			Predicate<String> knownDish) {
		Optional<String> reply = call(AiFeature.MENU, householdId, userId, MENU_PROMPT,
				"질문: " + question + "\n\n" + context(results), menuSchema(), MENU_MAX_TOKENS);
		if (reply.isEmpty()) {
			return List.of();
		}
		List<String> names = menuNames(reply.get());
		List<String> menus = validMenus(names, results, knownDish);
		// 어떤 이름이 왜 빠졌는지 보려고 남긴다 (메뉴 이름뿐, 개인 정보 없음)
		log.info("메뉴 후보: AI {} → 통과 {}", names, menus);
		if (names.isEmpty()) {
			log.info("메뉴 후보를 읽지 못한 AI 응답: {}", reply.get().length() > 300 ? reply.get().substring(0, 300) : reply.get());
		}
		return menus;
	}

	/** 검색 요약을 참고해 쓴 레시피 초안. 규칙 검사는 부르는 쪽이 한다. 실패하면 비어 있음 */
	public Optional<RecipeDraft> recipe(Long householdId, Long userId, String menuName, List<SearchResult> results) {
		return call(AiFeature.RECIPE_GEN, householdId, userId, RECIPE_PROMPT,
				"메뉴: " + menuName + "\n\n" + context(results), recipeSchema(), RECIPE_MAX_TOKENS)
			.flatMap(text -> {
				try {
					return Optional.ofNullable(jsonMapper.readValue(text, RecipeDraft.class));
				}
				catch (JacksonException ex) {
					log.warn("레시피 정리 AI 응답을 JSON으로 읽지 못함: {}", ex.getOriginalMessage());
					return Optional.empty();
				}
			});
	}

	/**
	 * 요리 이름으로 볼 수 있는 것만 남긴다. 근거: 검색 결과에 나왔거나 우리 레시피 DB에 있는 이름
	 * (작은 모델은 검색 결과에 없는 흔한 요리를 대기도 한다. DB에 있으면 실제 요리다)
	 */
	static List<String> validMenus(List<String> names, List<SearchResult> results, Predicate<String> knownDish) {
		if (names == null) {
			return List.of();
		}
		String evidence = RecipeNames.normalize(String.join(" ",
				results.stream().map(r -> r.title() + " " + r.description()).toList()));
		Set<String> seen = new LinkedHashSet<>();
		List<String> menus = new ArrayList<>();
		for (String name : names) {
			String clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
			String key = RecipeNames.normalize(clean);
			boolean dishLike = key.length() >= 2 && clean.length() <= MAX_MENU_NAME
					&& clean.split(" ").length <= MAX_MENU_WORDS && NOT_DISH_WORDS.stream().noneMatch(key::contains);
			if (!dishLike || !(evidence.contains(key) || knownDish.test(clean)) || !seen.add(key)) {
				continue;
			}
			menus.add(clean);
			if (menus.size() == MAX_MENUS) {
				break;
			}
		}
		return menus;
	}

	/** AI 응답 글. 호출이 실패했거나 비어 있으면 비어 있음 */
	private Optional<String> call(AiFeature feature, Long householdId, Long userId, String system, String user,
			Map<String, Object> schema, int maxTokens) {
		String model = properties.textModel();
		Prompt prompt = new Prompt(List.of(new SystemMessage(system), new UserMessage(user)),
				properties.provider().structuredOptions(model, maxTokens, jsonMapper.writeValueAsString(schema)));
		ChatResponse response;
		try {
			response = gateway.call(new AiRequest(feature, householdId, userId, model, prompt));
		}
		catch (AiCallException ex) {
			log.warn("메뉴 찾기 AI 호출 실패 feature={} code={}", feature, ex.getCode());
			return Optional.empty();
		}
		String text = response.getResult() == null ? null : response.getResult().getOutput().getText();
		return text == null || text.isBlank() ? Optional.empty() : Optional.of(stripCodeFence(text));
	}

	/**
	 * 응답에서 메뉴 이름을 꺼낸다. 작은 모델은 형식을 조금씩 바꿔 답하므로 너그럽게 읽는다:
	 * {"menus":["가"]}, ["가"], {"menus":[{"name":"가"}]}, 다른 이름의 배열 칸
	 */
	List<String> menuNames(String text) {
		JsonNode root;
		try {
			root = jsonMapper.readTree(text);
		}
		catch (JacksonException ex) {
			return List.of();
		}
		JsonNode array = root.isArray() ? root : root.path("menus");
		if (!array.isArray()) {
			array = root.valueStream().filter(JsonNode::isArray).findFirst().orElse(null);
		}
		if (array == null) {
			return List.of();
		}
		List<String> names = new ArrayList<>();
		for (JsonNode item : array) {
			JsonNode name = item.isObject() ? firstText(item, "name", "menu", "title", "dish") : item;
			if (name != null && name.isString() && !name.asString().isBlank()) {
				names.add(name.asString());
			}
		}
		return names;
	}

	private static JsonNode firstText(JsonNode object, String... fields) {
		for (String field : fields) {
			if (object.path(field).isString()) {
				return object.get(field);
			}
		}
		return null;
	}

	static String stripCodeFence(String text) {
		String trimmed = text.strip();
		if (trimmed.startsWith("```")) {
			int firstLineEnd = trimmed.indexOf('\n');
			int end = trimmed.lastIndexOf("```");
			if (firstLineEnd > 0 && end > firstLineEnd) {
				return trimmed.substring(firstLineEnd + 1, end).strip();
			}
		}
		return trimmed;
	}

	/** 검색 결과를 번호 붙인 줄로. 요약이 길면 자른다 (작은 모델의 문맥을 아끼려고) */
	static String context(List<SearchResult> results) {
		StringBuilder text = new StringBuilder("검색 결과:\n");
		for (int i = 0; i < results.size(); i++) {
			SearchResult r = results.get(i);
			String description = r.description().length() > 160 ? r.description().substring(0, 160) : r.description();
			text.append(i + 1).append(". ").append(r.title()).append(" — ").append(description).append('\n');
		}
		return text.toString();
	}

	static Map<String, Object> menuSchema() {
		Map<String, Object> props = new LinkedHashMap<>();
		props.put("menus", Map.of("type", "array", "items", Map.of("type", "string")));
		return object(props);
	}

	static Map<String, Object> recipeSchema() {
		Map<String, Object> ingredient = new LinkedHashMap<>();
		ingredient.put("name", Map.of("type", "string"));
		ingredient.put("amount", Map.of("type", "string"));
		Map<String, Object> props = new LinkedHashMap<>();
		props.put("title", Map.of("type", "string"));
		props.put("ingredients", Map.of("type", "array", "items", object(ingredient)));
		props.put("steps", Map.of("type", "array", "items", Map.of("type", "string")));
		return object(props);
	}

	private static Map<String, Object> object(Map<String, Object> props) {
		return Map.of("type", "object", "properties", props, "required", List.copyOf(props.keySet()),
				"additionalProperties", false);
	}

}
