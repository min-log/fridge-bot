package com.fridgebot.ai;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.AnthropicServiceException;
import com.fridgebot.common.ApiException;
import com.fridgebot.common.TimeConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;

/**
 * 모든 AI 호출이 거치는 곳 (설계 6.1).
 * 하루 호출 제한 → 월 비용 상한 → 호출(타임아웃·429·5xx만 재시도) → 토큰·비용·지연 기록 순서로 처리한다.
 * 기능별 폴백은 {@link AiCallException}을 받은 쪽이 정한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiGateway {

	private static final String DAILY_PREFIX = "ai:daily:";

	private final ChatModel chatModel;

	/** 임베딩을 끄면(AI_EMBEDDING_PROVIDER=none) 없다 */
	private final ObjectProvider<EmbeddingModel> embeddingModel;

	private final AiUsageLogRepository usageLogRepository;

	private final StringRedisTemplate redis;

	private final AiProperties properties;

	private final Clock clock;

	/**
	 * 사용자의 오늘 호출 횟수를 하나 올린다. 제한을 넘으면 429.
	 * 요청을 받는 시점(업로드·다시 시도)에 불러 사용자에게 바로 알린다. Redis INCR라 동시에 눌러도 정확히 센다.
	 */
	public void acquireDailyQuota(AiFeature feature, Long userId) {
		LocalDate today = TimeConfig.today(clock);
		String key = DAILY_PREFIX + feature + ":" + userId + ":" + today;
		Long count = redis.opsForValue().increment(key);
		if (count != null && count == 1) {
			redis.expire(key, Duration.ofDays(2));
		}
		if (count != null && count > feature.dailyLimitPerUser()) {
			redis.opsForValue().decrement(key);
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI_DAILY_LIMIT",
					"오늘 사용할 수 있는 횟수를 다 썼어요. 내일 다시 시도해 주세요.");
		}
	}

	/** 이 사용자가 오늘 쓴 횟수 (기능별). 하루 제한과 같은 키를 읽는다 */
	public Map<AiFeature, Integer> usedToday(Long userId, List<AiFeature> features) {
		LocalDate today = TimeConfig.today(clock);
		List<String> values = redis.opsForValue()
			.multiGet(features.stream().map(f -> DAILY_PREFIX + f + ":" + userId + ":" + today).toList());
		Map<AiFeature, Integer> used = new EnumMap<>(AiFeature.class);
		for (int i = 0; i < features.size(); i++) {
			String value = values == null ? null : values.get(i);
			used.put(features.get(i), value == null ? 0 : Integer.parseInt(value));
		}
		return used;
	}

	/** 이번 달 서비스 전체 AI 비용이 상한에 닿았는가 (닿으면 AI 기능은 폴백만 동작) */
	public boolean monthlyBudgetReached() {
		return monthSpent().compareTo(properties.monthlyBudgetUsd()) >= 0;
	}

	public ChatResponse call(AiRequest request) {
		checkMonthlyBudget();
		long started = System.nanoTime();
		List<Duration> backoff = properties.retryBackoff();
		AiCallException failure = null;
		for (int attempt = 0; attempt <= backoff.size(); attempt++) {
			if (attempt > 0) {
				sleep(backoff.get(attempt - 1));
			}
			try {
				return succeeded(request, chatModel.call(request.prompt()), started);
			}
			catch (AiCallException ex) {
				throw ex;
			}
			catch (RuntimeException ex) {
				if (Thread.interrupted()) {
					// 사용자가 멈췄다 (영수증 읽기 화면을 나감). 다시 시도하지 않는다.
					// 인터럽트 표시는 지운다: 남아 있으면 이어지는 기록 저장(DB)이 실패할 수 있다
					failure = new AiCallException("AI_CANCELLED", "호출을 멈춤", ex);
					break;
				}
				failure = classify(ex);
				log.warn("AI 호출 실패 feature={} attempt={} code={}: {}", request.feature(), attempt + 1,
						failure.getCode(), ex.toString());
				if (!retryable(failure.getCode())) {
					break;
				}
			}
		}
		record(request, 0, 0, started, failure.getCode());
		throw failure;
	}

	/** 임베딩을 켰는가 */
	public boolean embeddingEnabled() {
		return embeddingModel.getIfAvailable() != null;
	}

	/**
	 * 글 여러 개를 한 번에 임베딩한다 (순서대로). 재시도·기록은 call과 같다.
	 * 로컬 모델만 쓰므로 비용은 0으로 기록하고 월 비용 상한을 보지 않는다
	 * @throws AiCallException 임베딩을 껐으면 AI_EMBEDDING_OFF
	 */
	public List<float[]> embed(AiFeature feature, Long householdId, Long userId, List<String> texts) {
		EmbeddingModel model = embeddingModel.getIfAvailable();
		if (model == null) {
			throw new AiCallException("AI_EMBEDDING_OFF", "임베딩을 켜지 않음", null);
		}
		AiRequest request = new AiRequest(feature, householdId, userId, properties.embeddingModel(), null);
		long started = System.nanoTime();
		List<Duration> backoff = properties.retryBackoff();
		AiCallException failure = null;
		for (int attempt = 0; attempt <= backoff.size(); attempt++) {
			if (attempt > 0) {
				sleep(backoff.get(attempt - 1));
			}
			try {
				List<float[]> vectors = model.embed(texts);
				if (vectors.size() != texts.size()) {
					failure = new AiCallException("AI_ERROR", "임베딩 개수가 다름", null);
					break;
				}
				recordFree(request, started, null);
				return vectors;
			}
			catch (RuntimeException ex) {
				failure = classify(ex);
				log.warn("임베딩 실패 feature={} attempt={} code={}: {}", feature, attempt + 1, failure.getCode(),
						ex.toString());
				if (!retryable(failure.getCode())) {
					break;
				}
			}
		}
		recordFree(request, started, failure.getCode());
		throw failure;
	}

	private void recordFree(AiRequest request, long started, String errorCode) {
		long latencyMs = Duration.ofNanos(System.nanoTime() - started).toMillis();
		usageLogRepository.save(new AiUsageLog(request, request.model(), 0, 0, latencyMs, BigDecimal.ZERO, errorCode,
				clock.instant()));
	}

	private ChatResponse succeeded(AiRequest request, ChatResponse response, long started) {
		Usage usage = response.getMetadata().getUsage();
		int input = usage.getPromptTokens() == null ? 0 : usage.getPromptTokens();
		int output = usage.getCompletionTokens() == null ? 0 : usage.getCompletionTokens();
		String finishReason = response.getResult() == null ? null
				: response.getResult().getMetadata().getFinishReason();
		// 안전 분류기가 거절하면 content를 믿을 수 없다. 토큰은 쓰였으니 기록한다
		if ("refusal".equalsIgnoreCase(finishReason)) {
			record(request, input, output, started, "AI_REFUSED");
			throw new AiCallException("AI_REFUSED", "모델이 응답을 거절함", null);
		}
		record(request, input, output, started, null);
		return response;
	}

	private void checkMonthlyBudget() {
		BigDecimal spent = monthSpent();
		if (spent.compareTo(properties.monthlyBudgetUsd()) >= 0) {
			log.warn("이번 달 AI 비용 상한에 도달해 호출하지 않음: spent={} budget={}", spent, properties.monthlyBudgetUsd());
			throw new AiCallException("BUDGET_EXCEEDED", "이번 달 AI 비용 상한에 도달함", null);
		}
	}

	private BigDecimal monthSpent() {
		Instant monthStart = TimeConfig.today(clock).withDayOfMonth(1).atStartOfDay(TimeConfig.APP_ZONE).toInstant();
		return usageLogRepository.sumCostSince(monthStart);
	}

	private void record(AiRequest request, int input, int output, long started, String errorCode) {
		long latencyMs = Duration.ofNanos(System.nanoTime() - started).toMillis();
		BigDecimal cost = properties.provider().costUsd(request.model(), input, output);
		usageLogRepository.save(new AiUsageLog(request, request.model(), input, output, latencyMs, cost, errorCode,
				clock.instant()));
	}

	static AiCallException classify(RuntimeException ex) {
		if (ex instanceof AnthropicServiceException service) {
			int status = service.statusCode();
			if (status == 429) {
				return new AiCallException("AI_RATE_LIMITED", "호출 한도 초과", ex);
			}
			if (status == 408) {
				return new AiCallException("AI_TIMEOUT", "응답 시간 초과", ex);
			}
			if (status >= 500) {
				return new AiCallException("AI_SERVER_ERROR", "AI 서버 오류 " + status, ex);
			}
			if (status == 401 || status == 403) {
				return new AiCallException("AI_AUTH_FAILED", "API 키 오류", ex);
			}
			return new AiCallException("AI_REJECTED", "요청 오류 " + status, ex);
		}
		if (ex instanceof AnthropicIoException || ex instanceof AnthropicRetryableException) {
			return new AiCallException("AI_TIMEOUT", "연결 실패 또는 시간 초과", ex);
		}
		// Ollama(Spring AI RestClient): 4xx는 NonTransient, 5xx는 Transient, 연결 실패·시간 초과는 ResourceAccess
		if (ex instanceof NonTransientAiException) {
			return new AiCallException("AI_REJECTED", "요청 오류", ex);
		}
		if (ex instanceof TransientAiException) {
			return new AiCallException("AI_SERVER_ERROR", "AI 서버 오류", ex);
		}
		if (ex instanceof ResourceAccessException) {
			return new AiCallException("AI_TIMEOUT", "연결 실패 또는 시간 초과", ex);
		}
		return new AiCallException("AI_ERROR", "알 수 없는 오류", ex);
	}

	private static boolean retryable(String code) {
		return switch (code) {
			case "AI_RATE_LIMITED", "AI_TIMEOUT", "AI_SERVER_ERROR" -> true;
			default -> false;
		};
	}

	private static void sleep(Duration duration) {
		if (duration.isZero()) {
			return;
		}
		try {
			Thread.sleep(duration);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new AiCallException("AI_ERROR", "재시도 대기 중 중단됨", ex);
		}
	}

}
