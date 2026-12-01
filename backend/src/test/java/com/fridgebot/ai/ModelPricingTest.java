package com.fridgebot.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ModelPricingTest {

	@Test
	void costIsPerMillionTokens() {
		// 입력 1500 × $4/M + 출력 400 × $20/M = 0.006 + 0.008
		assertThat(ModelPricing.costUsd("claude-opus-5-5", 1500, 400)).isEqualByComparingTo("0.014");
		assertThat(ModelPricing.costUsd("claude-haiku-5-5", 1_000_000, 0)).isEqualByComparingTo("0.10");
	}

	@Test
	void unknownModelUsesMostExpensivePrice() {
		assertThat(ModelPricing.costUsd("some-new-model", 1500, 400)).isEqualByComparingTo("0.014");
	}

}
