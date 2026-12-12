package com.fridgebot.stats;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MonthlyStatsTest {

	@Test
	void discardPercentIsDiscardedOverConsumedPlusDiscarded() {
		assertThat(MonthlyStats.Month.discardPercent(3, 1)).isEqualTo(25);
		assertThat(MonthlyStats.Month.discardPercent(2, 1)).isEqualTo(33);
		assertThat(MonthlyStats.Month.discardPercent(0, 2)).isEqualTo(100);
		// 먹은 것도 버린 것도 없으면 비율을 말할 수 없다
		assertThat(MonthlyStats.Month.discardPercent(0, 0)).isNull();
	}

}
