package com.fridgebot.ai;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AiUsageLogRepository extends JpaRepository<AiUsageLog, Long> {

	/** 서비스 전체의 기간 내 AI 비용 합계 (월 상한은 가구별이 아니라 운영 비용 전체에 건다) */
	@Query("select coalesce(sum(l.costUsd), 0) from AiUsageLog l where l.createdAt >= :from")
	BigDecimal sumCostSince(Instant from);

	List<AiUsageLog> findByHouseholdIdOrderByIdAsc(Long householdId);

	/** 가구의 기간 내 기록을 기능·모델별로 묶는다 (AI 사용량 화면) */
	@Query("""
			select new com.fridgebot.ai.AiUsageLogRepository$Group(l.feature, l.model, count(l),
			       sum(case when l.success = true then 0L else 1L end), sum(l.inputTokens), sum(l.outputTokens),
			       sum(l.costUsd), avg(l.latencyMs))
			from AiUsageLog l
			where l.householdId = :householdId and l.createdAt >= :from and l.createdAt < :to
			group by l.feature, l.model""")
	List<Group> groupByFeatureAndModel(Long householdId, Instant from, Instant to);

	record Group(AiFeature feature, String model, Long calls, Long failures, Long inputTokens, Long outputTokens,
			BigDecimal costUsd, Double avgLatencyMs) {
	}

}
