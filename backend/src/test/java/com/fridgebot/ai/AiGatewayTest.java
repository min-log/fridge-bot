package com.fridgebot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.fridgebot.support.StubChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.data.redis.core.StringRedisTemplate;

class AiGatewayTest {

	static final Instant NOW = Instant.parse("2026-12-15T03:00:00Z");

	ChatModel chatModel = mock(ChatModel.class);

	AiUsageLogRepository logs = mock(AiUsageLogRepository.class);

	AiGateway gateway;

	AiRequest request = new AiRequest(AiFeature.RECEIPT, 1L, 2L, "claude-opus-5-5", new Prompt("hi"));

	@BeforeEach
	void setUp() {
		AiProperties properties = new AiProperties(AiProvider.ANTHROPIC, "claude-opus-5-5", "claude-opus-5-5", new BigDecimal("5"),
				List.of(Duration.ZERO, Duration.ZERO));
		gateway = new AiGateway(chatModel, logs, mock(StringRedisTemplate.class), properties,
				Clock.fixed(NOW, ZoneOffset.UTC));
		when(logs.sumCostSince(any())).thenReturn(BigDecimal.ZERO);
	}

	@Test
	void recordsTokensAndCostOnSuccess() {
		when(chatModel.call(any(Prompt.class))).thenReturn(StubChatModel.response("{}", "end_turn"));

		gateway.call(request);

		AiUsageLog log = savedLog();
		assertThat(log.isSuccess()).isTrue();
		assertThat(log.getInputTokens()).isEqualTo(1500);
		assertThat(log.getOutputTokens()).isEqualTo(400);
		assertThat(log.getCostUsd()).isEqualByComparingTo("0.014");
		assertThat(log.getFeature()).isEqualTo(AiFeature.RECEIPT);
	}

	@Test
	void retriesTimeoutRateLimitAndServerErrorsTwice() {
		when(chatModel.call(any(Prompt.class))).thenThrow(serverError(529))
			.thenThrow(rateLimited())
			.thenReturn(StubChatModel.response("{}", "end_turn"));

		gateway.call(request);

		verify(chatModel, times(3)).call(any(Prompt.class));
		assertThat(savedLog().isSuccess()).isTrue();
	}

	@Test
	void givesUpAfterTwoRetries() {
		when(chatModel.call(any(Prompt.class))).thenThrow(new AnthropicIoException("timeout"));

		assertThatThrownBy(() -> gateway.call(request)).isInstanceOfSatisfying(AiCallException.class,
				ex -> assertThat(ex.getCode()).isEqualTo("AI_TIMEOUT"));
		verify(chatModel, times(3)).call(any(Prompt.class));
		AiUsageLog log = savedLog();
		assertThat(log.isSuccess()).isFalse();
		assertThat(log.getErrorCode()).isEqualTo("AI_TIMEOUT");
		assertThat(log.getCostUsd()).isEqualByComparingTo("0");
	}

	@Test
	void doesNotRetryBadRequestOrAuthErrors() {
		when(chatModel.call(any(Prompt.class))).thenThrow(BadRequestException.builder()
			.headers(Headers.builder().build())
			.body(JsonValue.from("bad"))
			.build());
		assertThatThrownBy(() -> gateway.call(request)).isInstanceOfSatisfying(AiCallException.class,
				ex -> assertThat(ex.getCode()).isEqualTo("AI_REJECTED"));
		verify(chatModel, times(1)).call(any(Prompt.class));

		assertThat(AiGateway.classify(UnauthorizedException.builder()
			.headers(Headers.builder().build())
			.body(JsonValue.from("no"))
			.build()).getCode()).isEqualTo("AI_AUTH_FAILED");
	}

	@Test
	void refusalIsFailureButTokensAreRecorded() {
		when(chatModel.call(any(Prompt.class))).thenReturn(StubChatModel.response("", "refusal"));

		assertThatThrownBy(() -> gateway.call(request)).isInstanceOfSatisfying(AiCallException.class,
				ex -> assertThat(ex.getCode()).isEqualTo("AI_REFUSED"));
		verify(chatModel, times(1)).call(any(Prompt.class));
		AiUsageLog log = savedLog();
		assertThat(log.getErrorCode()).isEqualTo("AI_REFUSED");
		assertThat(log.getInputTokens()).isEqualTo(1500);
	}

	@Test
	void stopsCallingWhenMonthlyBudgetIsSpent() {
		when(logs.sumCostSince(any())).thenReturn(new BigDecimal("5.000001"));

		assertThatThrownBy(() -> gateway.call(request)).isInstanceOfSatisfying(AiCallException.class,
				ex -> assertThat(ex.getCode()).isEqualTo("BUDGET_EXCEEDED"));
		verifyNoInteractions(chatModel);
		// 한국 시간 기준 이번 달 1일 0시부터 합산
		verify(logs).sumCostSince(Instant.parse("2026-11-30T15:00:00Z"));
	}

	AiUsageLog savedLog() {
		ArgumentCaptor<AiUsageLog> captor = ArgumentCaptor.forClass(AiUsageLog.class);
		verify(logs).save(captor.capture());
		return captor.getValue();
	}

	static InternalServerException serverError(int status) {
		return InternalServerException.builder()
			.statusCode(status)
			.headers(Headers.builder().build())
			.body(JsonValue.from("overloaded"))
			.build();
	}

	static RateLimitException rateLimited() {
		return RateLimitException.builder().headers(Headers.builder().build()).body(JsonValue.from("slow")).build();
	}

}
