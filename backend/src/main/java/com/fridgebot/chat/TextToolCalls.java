package com.fridgebot.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 작은 로컬 모델(qwen2.5:7b 등)은 도구를 부를 때 정해진 형식 대신 답 글에 JSON을 그대로 쓰기도 한다:
 * {@code 확인할게요. {"name": "searchInventory", "arguments": {"name": ""}}}.
 * 그런 글에서 아는 도구 이름의 호출을 찾아 정식 도구 호출로 바꾼다. 사용자에게 JSON이 보이지 않게 한다
 */
final class TextToolCalls {

	private TextToolCalls() {
	}

	/** 글 속 도구 호출이 있으면 도구를 부르는 응답으로 바꾼 것, 없으면 그대로 */
	static ChatResponse recover(ChatResponse response, Set<String> toolNames, JsonMapper jsonMapper) {
		if (response.hasToolCalls() || response.getResult() == null) {
			return response;
		}
		String text = response.getResult().getOutput().getText();
		List<AssistantMessage.ToolCall> calls = find(text, toolNames, jsonMapper);
		if (calls.isEmpty()) {
			return response;
		}
		AssistantMessage message = AssistantMessage.builder().content("").toolCalls(calls).build();
		return new ChatResponse(List.of(new Generation(message, response.getResult().getMetadata())),
				response.getMetadata());
	}

	static List<AssistantMessage.ToolCall> find(String text, Set<String> toolNames, JsonMapper jsonMapper) {
		List<AssistantMessage.ToolCall> calls = new ArrayList<>();
		if (text == null) {
			return calls;
		}
		int from = 0;
		while (true) {
			int start = text.indexOf('{', from);
			if (start < 0) {
				return calls;
			}
			int end = matchingBrace(text, start);
			if (end < 0) {
				return calls;
			}
			Optional<AssistantMessage.ToolCall> call = call(text.substring(start, end + 1), toolNames, jsonMapper,
					calls.size());
			call.ifPresent(calls::add);
			// 찾았으면 그 뒤부터, 아니면 안쪽 괄호도 본다
			from = call.isPresent() ? end + 1 : start + 1;
		}
	}

	private static Optional<AssistantMessage.ToolCall> call(String json, Set<String> toolNames,
			JsonMapper jsonMapper, int index) {
		JsonNode node;
		try {
			node = jsonMapper.readTree(json);
		}
		catch (JacksonException ex) {
			return Optional.empty();
		}
		JsonNode name = node.get("name");
		if (name == null || !name.isString() || !toolNames.contains(name.asString())) {
			return Optional.empty();
		}
		JsonNode arguments = node.has("arguments") ? node.get("arguments") : node.get("parameters");
		String args = arguments == null || arguments.isNull() ? "{}"
				: arguments.isString() ? arguments.asString() : jsonMapper.writeValueAsString(arguments);
		return Optional.of(new AssistantMessage.ToolCall("text-call-" + index, "function", name.asString(), args));
	}

	/** 문자열 안의 괄호는 세지 않는다 */
	private static int matchingBrace(String text, int start) {
		int depth = 0;
		boolean inString = false;
		for (int i = start; i < text.length(); i++) {
			char c = text.charAt(i);
			if (inString) {
				if (c == '\\') {
					i++;
				}
				else if (c == '"') {
					inString = false;
				}
			}
			else if (c == '"') {
				inString = true;
			}
			else if (c == '{') {
				depth++;
			}
			else if (c == '}' && --depth == 0) {
				return i;
			}
		}
		return -1;
	}

}
