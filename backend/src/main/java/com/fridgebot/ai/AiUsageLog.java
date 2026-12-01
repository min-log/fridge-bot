package com.fridgebot.ai;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** AI 호출 한 번(재시도 포함)의 기록. 월 비용 상한과 실패율 집계에 쓴다. */
@Entity
@Table(name = "ai_usage_logs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiUsageLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private Long householdId;

	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AiFeature feature;

	@Column(nullable = false)
	private String model;

	private int inputTokens;

	private int outputTokens;

	@Column(nullable = false)
	private BigDecimal costUsd;

	private int latencyMs;

	private boolean success;

	private String errorCode;

	@Column(nullable = false)
	private Instant createdAt;

	AiUsageLog(AiRequest request, String model, int inputTokens, int outputTokens, long latencyMs,
			String errorCode, Instant createdAt) {
		this.householdId = request.householdId();
		this.userId = request.userId();
		this.feature = request.feature();
		this.model = model;
		this.inputTokens = inputTokens;
		this.outputTokens = outputTokens;
		this.costUsd = ModelPricing.costUsd(model, inputTokens, outputTokens);
		this.latencyMs = (int) Math.min(latencyMs, Integer.MAX_VALUE);
		this.success = errorCode == null;
		this.errorCode = errorCode;
		this.createdAt = createdAt;
	}

}
