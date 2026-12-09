package com.fridgebot.chat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 대화의 앞 내용 (ADR 0028). 질문과 최종 답 글만 최근 6번 둔다. 도구 결과는 두지 않아 매번 새로 확인한다.
 * 키에 사용자 ID를 넣어 다른 사람의 대화 ID를 알아도 읽지 못한다. 하루 지나면 사라진다
 */
@Component
@RequiredArgsConstructor
class ChatHistory {

	static final int MAX_TURNS = 6;

	static final Duration TTL = Duration.ofDays(1);

	private final StringRedisTemplate redis;

	private final JsonMapper jsonMapper;

	List<Message> messages(Long userId, String conversationId) {
		List<String> turns = redis.opsForList().range(key(userId, conversationId), 0, -1);
		List<Message> messages = new ArrayList<>();
		if (turns == null) {
			return messages;
		}
		for (String json : turns) {
			Turn turn = jsonMapper.readValue(json, Turn.class);
			messages.add(new UserMessage(turn.question()));
			messages.add(AssistantMessage.builder().content(turn.answer()).build());
		}
		return messages;
	}

	void append(Long userId, String conversationId, String question, String answer) {
		String key = key(userId, conversationId);
		redis.opsForList().rightPush(key, jsonMapper.writeValueAsString(new Turn(question, answer)));
		redis.opsForList().trim(key, -MAX_TURNS, -1);
		redis.expire(key, TTL);
	}

	private static String key(Long userId, String conversationId) {
		return "chat:" + userId + ":" + conversationId;
	}

	record Turn(String question, String answer) {
	}

}
