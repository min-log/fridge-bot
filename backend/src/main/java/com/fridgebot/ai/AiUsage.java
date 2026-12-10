package com.fridgebot.ai;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/**
 * 우리 가구의 한 달 AI 사용량 (설계 6, 운영 API). 비용은 모델 가격표로 계산한 달러, 로컬 모델은 0.
 *
 * @param budgetReached 이번 달 서비스 전체 비용이 상한에 닿아 AI 기능이 폴백만 동작하는가. 금액은 운영 정보라 주지 않는다
 * @param features 기능별. 사용자가 쓰는 기능은 쓰지 않았어도 넣어 오늘 남은 횟수를 보인다
 * @param models 모델별 (영수증 모델 비교 기록에 쓴다)
 */
public record AiUsage(YearMonth month, long calls, long failures, BigDecimal costUsd, boolean budgetReached,
		List<Feature> features, List<Model> models) {

	/**
	 * @param usedToday 이 사용자가 오늘 쓴 횟수. 하루 제한은 사람마다 센다
	 * @param dailyLimit 사람 한 명의 하루 제한
	 */
	public record Feature(AiFeature feature, long calls, long failures, BigDecimal costUsd, long inputTokens,
			long outputTokens, Long avgLatencyMs, int usedToday, int dailyLimit) {
	}

	public record Model(String model, long calls, long failures, BigDecimal costUsd, Long avgLatencyMs) {
	}

}
