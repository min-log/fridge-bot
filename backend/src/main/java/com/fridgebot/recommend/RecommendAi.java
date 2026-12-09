package com.fridgebot.recommend;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fridgebot.ai.AiCallException;
import com.fridgebot.ai.AiFeature;
import com.fridgebot.ai.AiGateway;
import com.fridgebot.ai.AiProperties;
import com.fridgebot.ai.AiRequest;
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
 * 후보 레시피 중에서 AI가 3개를 골라 이유를 쓴다 (설계 2.6). 후보 밖의 레시피는 받지 않는다
 */
@Slf4j
@Component
@RequiredArgsConstructor
class RecommendAi {

	static final int PICKS = 3;

	static final int MAX_REASON = 80;

	static final String SYSTEM = """
			너는 냉장고 재료로 오늘 해 먹을 요리를 골라 주는 도우미야.
			주어진 후보 레시피 중에서만 3개를 골라. 후보에 없는 요리를 만들지 마.
			유통기한이 가까운 재료를 쓰는 레시피, 가진 재료가 많고 모자란 재료가 적은 레시피를 먼저 골라.
			이유는 한 문장, 40자 안팎의 친근한 존댓말(~해요)로 써. 어떤 재료를 쓰는지 꼭 말해.
			번호는 id에만 써. 이유에는 번호를 쓰지 말고 요리 이름이나 재료로 말해.
			JSON으로만 답해: {"picks":[{"id":레시피번호,"reason":"이유"}]}""";

	static final Map<String, Object> SCHEMA = Map.of("type", "object", "properties",
			Map.of("picks", Map.of("type", "array", "items",
					Map.of("type", "object", "properties",
							Map.of("id", Map.of("type", "integer"), "reason", Map.of("type", "string")), "required",
							List.of("id", "reason"), "additionalProperties", false))),
			"required", List.of("picks"), "additionalProperties", false);

	private final AiGateway gateway;

	private final AiProperties properties;

	private final JsonMapper jsonMapper;

	/** 고른 레시피 번호 → 이유 (고른 순서). AI가 실패하거나 쓸 만한 답이 없으면 빈 지도 */
	Map<Long, String> pick(Long householdId, Long userId, List<String> expiring, List<Candidate> candidates) {
		String model = properties.textModel();
		Prompt prompt = new Prompt(List.of(new SystemMessage(SYSTEM), new UserMessage(userText(expiring, candidates))),
				properties.provider().structuredOptions(model, 600, jsonMapper.writeValueAsString(SCHEMA)));
		ChatResponse response;
		try {
			response = gateway.call(new AiRequest(AiFeature.RECOMMEND, householdId, userId, model, prompt));
		}
		catch (AiCallException ex) {
			log.warn("메뉴 추천 AI 호출 실패 code={}", ex.getCode());
			return Map.of();
		}
		String text = response.getResult() == null ? null : response.getResult().getOutput().getText();
		return picks(text, candidates.stream().map(Candidate::recipeId).collect(Collectors.toSet()));
	}

	static String userText(List<String> expiring, List<Candidate> candidates) {
		StringBuilder text = new StringBuilder();
		text.append("유통기한이 가까운 재료: ").append(expiring.isEmpty() ? "없음" : String.join(", ", expiring)).append("\n\n");
		text.append("후보 레시피:\n");
		for (Candidate c : candidates) {
			text.append("- 번호 ").append(c.recipeId()).append(": ").append(c.title());
			text.append(" / 있는 재료: ").append(c.owned().isEmpty() ? "없음" : String.join(", ", c.owned()));
			if (!c.expiring().isEmpty()) {
				text.append(" (임박: ").append(String.join(", ", c.expiring())).append(')');
			}
			text.append(" / 없는 재료: ").append(c.missing().isEmpty() ? "없음" : String.join(", ", c.missing()));
			text.append('\n');
		}
		return text.toString();
	}

	/** 사용자는 번호를 모른다: "번호 7의 된장국" → "된장국" */
	private static final Pattern NUMBER = Pattern.compile(
			"(레시피\\s*)?번호\\s*\\d+\\s*번?\\s*(의|인|은|는|이|가|을|를)?\\s*|\\d+\\s*번\\s*레시피(의|인|은|는|이|가|을|를)?\\s*");

	static String reason(String raw) {
		return NUMBER.matcher(raw).replaceAll("").strip();
	}

	/** 후보에 있는 번호만, 겹치지 않게, 이유가 있는 것만 3개까지. 작은 모델의 형식 흔들림은 너그럽게 읽는다 */
	Map<Long, String> picks(String text, Set<Long> allowed) {
		if (text == null || text.isBlank()) {
			return Map.of();
		}
		JsonNode root;
		try {
			root = jsonMapper.readTree(stripCodeFence(text));
		}
		catch (JacksonException ex) {
			return Map.of();
		}
		JsonNode array = root.isArray() ? root : root.path("picks");
		Map<Long, String> picks = new LinkedHashMap<>();
		List<JsonNode> nodes = new ArrayList<>();
		array.forEach(nodes::add);
		for (JsonNode node : nodes) {
			long id = node.path("id").asLong(-1);
			String reason = reason(node.path("reason").asString(""));
			if (!allowed.contains(id) || reason.isEmpty() || picks.containsKey(id)) {
				continue;
			}
			picks.put(id, reason.length() > MAX_REASON ? reason.substring(0, MAX_REASON - 1) + "…" : reason);
			if (picks.size() == PICKS) {
				break;
			}
		}
		return picks;
	}

	static String stripCodeFence(String text) {
		String trimmed = text.strip();
		if (trimmed.startsWith("```")) {
			int start = trimmed.indexOf('\n');
			int end = trimmed.lastIndexOf("```");
			if (start > 0 && end > start) {
				return trimmed.substring(start + 1, end).strip();
			}
		}
		return trimmed;
	}

}
