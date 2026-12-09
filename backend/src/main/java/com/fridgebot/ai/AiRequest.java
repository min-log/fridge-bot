package com.fridgebot.ai;

import org.springframework.ai.chat.prompt.Prompt;

/**
 * AiGateway로 보내는 호출 한 번.
 * @param model 기록용 모델 이름 (prompt 옵션의 모델과 같아야 한다)
 * @param prompt 채팅 호출의 프롬프트. 임베딩 기록에는 null
 */
public record AiRequest(AiFeature feature, Long householdId, Long userId, String model, Prompt prompt) {
}
