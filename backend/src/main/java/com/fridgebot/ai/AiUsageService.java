package com.fridgebot.ai;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AiUsageService {

	/** 화면에 하루 남은 횟수를 보일 기능 (임베딩은 서버가 혼자 부른다) */
	static final List<AiFeature> USER_FEATURES = List.of(AiFeature.RECEIPT, AiFeature.CHAT, AiFeature.RECOMMEND,
			AiFeature.MENU, AiFeature.RECIPE_GEN);

	private final AiUsageLogRepository usageLogRepository;

	private final AiGateway gateway;

	private final HouseholdService householdService;

	private final Clock clock;

	/** 그달(없으면 이번 달, 한국 시간) 우리 가구의 AI 사용량 */
	@Transactional(readOnly = true)
	public AiUsage monthly(Long userId, YearMonth month) {
		Long householdId = householdService.requireHouseholdId(userId);
		YearMonth target = month == null ? YearMonth.from(TimeConfig.today(clock)) : month;
		Instant from = target.atDay(1).atStartOfDay(TimeConfig.APP_ZONE).toInstant();
		Instant to = target.plusMonths(1).atDay(1).atStartOfDay(TimeConfig.APP_ZONE).toInstant();
		List<AiUsageLogRepository.Group> groups = usageLogRepository.groupByFeatureAndModel(householdId, from, to);
		Map<AiFeature, Integer> usedToday = gateway.usedToday(userId, USER_FEATURES);

		Map<AiFeature, List<AiUsageLogRepository.Group>> byFeature = groups.stream()
			.collect(Collectors.groupingBy(AiUsageLogRepository.Group::feature));
		List<AiUsage.Feature> features = Arrays.stream(AiFeature.values())
			.filter(f -> USER_FEATURES.contains(f) || byFeature.containsKey(f))
			.map(f -> {
				Totals t = Totals.of(byFeature.getOrDefault(f, List.of()));
				return new AiUsage.Feature(f, t.calls, t.failures, t.costUsd, t.inputTokens, t.outputTokens,
						t.avgLatencyMs, usedToday.getOrDefault(f, 0), f.dailyLimitPerUser());
			})
			.toList();
		List<AiUsage.Model> models = groups.stream()
			.collect(Collectors.groupingBy(AiUsageLogRepository.Group::model))
			.entrySet()
			.stream()
			.map(e -> {
				Totals t = Totals.of(e.getValue());
				return new AiUsage.Model(e.getKey(), t.calls, t.failures, t.costUsd, t.avgLatencyMs);
			})
			.sorted(Comparator.comparingLong(AiUsage.Model::calls).reversed().thenComparing(AiUsage.Model::model))
			.toList();
		Totals all = Totals.of(groups);
		return new AiUsage(target, all.calls, all.failures, all.costUsd, gateway.monthlyBudgetReached(), features,
				models);
	}

	/** 여러 묶음을 더한다. 평균 지연은 호출 수로 가중 평균, 호출이 없으면 null */
	private record Totals(long calls, long failures, BigDecimal costUsd, long inputTokens, long outputTokens,
			Long avgLatencyMs) {

		static Totals of(List<AiUsageLogRepository.Group> groups) {
			long calls = sum(groups, AiUsageLogRepository.Group::calls);
			double latency = groups.stream()
				.mapToDouble(g -> (g.avgLatencyMs() == null ? 0 : g.avgLatencyMs()) * g.calls())
				.sum();
			return new Totals(calls, sum(groups, AiUsageLogRepository.Group::failures),
					groups.stream()
						.map(AiUsageLogRepository.Group::costUsd)
						.reduce(BigDecimal.ZERO, BigDecimal::add)
						.stripTrailingZeros(),
					sum(groups, AiUsageLogRepository.Group::inputTokens),
					sum(groups, AiUsageLogRepository.Group::outputTokens),
					calls == 0 ? null : Math.round(latency / calls));
		}

		private static long sum(List<AiUsageLogRepository.Group> groups,
				Function<AiUsageLogRepository.Group, Long> value) {
			return groups.stream().map(value).mapToLong(v -> v == null ? 0 : v).sum();
		}

	}

}
