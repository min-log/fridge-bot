package com.fridgebot.ai;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;

/**
 * 모델별 토큰 단가(입력·출력, 1M 토큰당 달러)로 호출 비용을 계산한다.
 * 목록에 없는 모델은 가장 비싼 단가로 계산해 월 상한이 늦게 걸리는 일이 없게 한다.
 */
@Slf4j
public final class ModelPricing {

	private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

	/** 2026-12 기준 Claude API 공개 가격 */
	private static final Map<String, Price> PRICES = Map.of(
			"claude-opus-5-5", new Price("4", "20"),
			"claude-sonnet-5-5", new Price("2", "10"),
			"claude-haiku-5-5", new Price("0.10", "0.50"));

	private static final Price MOST_EXPENSIVE = new Price("4", "20");

	private ModelPricing() {
	}

	public static BigDecimal costUsd(String model, long inputTokens, long outputTokens) {
		Price price = PRICES.get(model);
		if (price == null) {
			log.warn("단가를 모르는 모델이라 가장 비싼 단가로 계산함: {}", model);
			price = MOST_EXPENSIVE;
		}
		return price.input.multiply(BigDecimal.valueOf(inputTokens))
			.add(price.output.multiply(BigDecimal.valueOf(outputTokens)))
			.divide(MILLION, 6, RoundingMode.HALF_UP);
	}

	private record Price(BigDecimal input, BigDecimal output) {

		Price(String input, String output) {
			this(new BigDecimal(input), new BigDecimal(output));
		}

	}

}
