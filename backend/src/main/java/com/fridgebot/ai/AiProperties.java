package com.fridgebot.ai;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param provider AI를 부를 곳. 기본은 Claude API (AI_CHAT_PROVIDER, ADR 0023)
 * @param receiptModel 영수증 인식 모델. provider에 맞는 이름을 쓴다 (AI_RECEIPT_MODEL)
 * @param textModel 메뉴 찾기·레시피 정리 모델 (AI_TEXT_MODEL, 없으면 영수증 모델)
 * @param embeddingModel 레시피 추천용 임베딩 모델 (AI_EMBEDDING_MODEL). 임베딩을 켰을 때만 쓴다 (AI_EMBEDDING_PROVIDER)
 * @param monthlyBudgetUsd 한 달 AI 비용 상한. 넘으면 호출하지 않는다 (AI_MONTHLY_BUDGET_USD)
 * @param retryBackoff 재시도 전 대기 시간. 개수가 곧 최대 재시도 횟수
 */
@Validated
@ConfigurationProperties("app.ai")
public record AiProperties(@NotNull AiProvider provider, @NotBlank String receiptModel, @NotBlank String textModel,
		@NotBlank String embeddingModel, @NotNull @PositiveOrZero BigDecimal monthlyBudgetUsd,
		@NotNull List<Duration> retryBackoff) {
}
