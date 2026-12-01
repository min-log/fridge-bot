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

}
