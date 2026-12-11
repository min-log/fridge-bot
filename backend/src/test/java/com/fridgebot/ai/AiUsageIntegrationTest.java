package com.fridgebot.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZonedDateTime;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** AI 사용량 화면 (설계 6): 우리 가구 기록만, 기능별·모델별로 묶고, 오늘 남은 횟수는 사람마다 */
class AiUsageIntegrationTest extends IntegrationTestSupport {

	@Autowired
	HouseholdService householdService;

	@Autowired
	AiUsageLogRepository logs;

	@Autowired
	AiGateway gateway;

	@Autowired
	Clock clock;

	Long owner;

	Long ownerHousehold;

	Long neighbor;

	YearMonth thisMonth;

	@BeforeEach
	void setUp() {
		owner = newUser("나");
		ownerHousehold = householdService.create(owner, "우리 집").id();
		neighbor = newUser("옆집");
		householdService.create(neighbor, "옆집");
		thisMonth = YearMonth.from(TimeConfig.today(clock));
	}

	@Test
	void sumsOnlyMyHouseholdsCallsOfTheMonthByFeatureAndModel() {
		Instant now = clock.instant();
		log(ownerHousehold, owner, AiFeature.RECEIPT, "vision-a", "0.010", 100, null, now);
		log(ownerHousehold, owner, AiFeature.RECEIPT, "vision-a", "0", 300, "AI_TIMEOUT", now);
		log(ownerHousehold, owner, AiFeature.CHAT, "local-7b", "0", 50, null, now);
		// 지난달 기록과 다른 가구 기록은 세지 않는다
		log(ownerHousehold, owner, AiFeature.RECEIPT, "vision-a", "1", 100, null,
				ZonedDateTime.now(clock.withZone(TimeConfig.APP_ZONE)).minusMonths(1).toInstant());
		// 금액은 작게: 테스트 DB의 이번 달 합계가 월 상한(5달러)을 넘으면 다른 테스트의 AI 호출이 막힌다
		log(householdService.requireHouseholdId(neighbor), neighbor, AiFeature.CHAT, "vision-a", "0.009", 10, null, now);
		gateway.acquireDailyQuota(AiFeature.CHAT, owner);
		gateway.acquireDailyQuota(AiFeature.CHAT, owner);

		MvcTestResult result = usage(owner, thisMonth);

		assertThat(result).hasStatusOk();
		assertThat(result).bodyJson().extractingPath("$.calls").asNumber().isEqualTo(3);
		assertThat(result).bodyJson().extractingPath("$.failures").asNumber().isEqualTo(1);
		assertThat(result).bodyJson().extractingPath("$.costUsd").asNumber()
			.satisfies(n -> assertThat(new BigDecimal(n.toString())).isEqualByComparingTo("0.01"));
		assertThat(result).bodyJson().extractingPath("$.features[?(@.feature=='RECEIPT')].calls").asArray().containsExactly(2);
		assertThat(result).bodyJson().extractingPath("$.features[?(@.feature=='RECEIPT')].avgLatencyMs").asArray().containsExactly(200);
		assertThat(result).bodyJson().extractingPath("$.features[?(@.feature=='CHAT')].usedToday").asArray().containsExactly(2);
		assertThat(result).bodyJson().extractingPath("$.features[?(@.feature=='CHAT')].dailyLimit").asArray().containsExactly(50);
		// 쓰지 않은 기능도 오늘 남은 횟수를 보이려고 넣는다
		assertThat(result).bodyJson().extractingPath("$.features[?(@.feature=='MENU')].calls").asArray().containsExactly(0);
		assertThat(result).bodyJson().extractingPath("$.models[*].model").asArray().containsExactly("vision-a", "local-7b");
		assertThat(result).bodyJson().extractingPath("$.models[0].failures").asNumber().isEqualTo(1);
	}

	@Test
	void anotherMonthAndAnotherPersonsDailyCount() {
		log(ownerHousehold, owner, AiFeature.MENU, "vision-a", "0.5", 10, null,
				ZonedDateTime.now(clock.withZone(TimeConfig.APP_ZONE)).minusMonths(1).toInstant());
		gateway.acquireDailyQuota(AiFeature.MENU, owner);
		Long partner = newUser("같이 사는 사람");
		householdService.join(partner, householdService.getMine(owner).inviteCode());

		MvcTestResult lastMonth = usage(partner, thisMonth.minusMonths(1));

		// 같은 가구라 지난달 기록은 보이고, 오늘 횟수는 내 것만 센다
		assertThat(lastMonth).bodyJson().extractingPath("$.calls").asNumber().isEqualTo(1);
		assertThat(lastMonth).bodyJson().extractingPath("$.features[?(@.feature=='MENU')].usedToday").asArray().containsExactly(0);
		assertThat(usage(owner, thisMonth)).bodyJson().extractingPath("$.calls").asNumber().isEqualTo(0);
	}

	private MvcTestResult usage(Long userId, YearMonth month) {
		return mvc.get().uri("/api/ai-usage?month=" + month).header(HttpHeaders.AUTHORIZATION, bearer(userId)).exchange();
	}

	private void log(Long householdId, Long userId, AiFeature feature, String model, String cost, long latencyMs,
			String errorCode, Instant at) {
		logs.save(new AiUsageLog(new AiRequest(feature, householdId, userId, model, new Prompt("")), model, 10, 5,
				latencyMs, new BigDecimal(cost), errorCode, at));
	}

}
