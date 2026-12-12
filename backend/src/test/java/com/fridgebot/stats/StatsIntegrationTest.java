package com.fridgebot.stats;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.receipt.Receipt;
import com.fridgebot.receipt.ReceiptLine;
import com.fridgebot.receipt.ReceiptRepository;
import com.fridgebot.support.IntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 달별 통계: 확정한 영수증의 식비와 먹었어요·버렸어요 건수, 폐기 비율. 우리 가구만 */
class StatsIntegrationTest extends IntegrationTestSupport {

	@Autowired
	HouseholdService householdService;

	@Autowired
	ReceiptRepository receipts;

	@Autowired
	Clock clock;

	Long owner;

	Long neighbor;

	YearMonth thisMonth;

	@BeforeEach
	void setUp() {
		owner = newUser("나");
		householdService.create(owner, "우리 집");
		neighbor = newUser("옆집");
		householdService.create(neighbor, "옆집");
		thisMonth = YearMonth.from(TimeConfig.today(clock));
	}

	@Test
	void countsSpendingAndHowItemsWereUsedByMonthForMyHouseholdOnly() throws Exception {
		LocalDate today = TimeConfig.today(clock);
		receipt(owner, today, "12300");
		receipt(owner, today.minusMonths(2), "5000");
		receipt(neighbor, today, "99000");
		consume(owner, "계란", 1);
		consume(owner, "우유", 1);
		consume(owner, "두부", 1);
		discard(owner, "상추", "EXPIRED");
		discard(neighbor, "옆집상추", "SPOILED");

		MvcTestResult result = stats(owner, 3);

		assertThat(result).hasStatusOk();
		assertThat(result).bodyJson().extractingPath("$.months[*].month").asArray()
			.containsExactly(thisMonth.minusMonths(2).toString(), thisMonth.minusMonths(1).toString(), thisMonth.toString());
		assertThat(result).bodyJson().extractingPath("$.months[2].spending").asNumber()
			.satisfies(n -> assertThat(new BigDecimal(n.toString())).isEqualByComparingTo("12300"));
		assertThat(result).bodyJson().extractingPath("$.months[2].receipts").asNumber().isEqualTo(1);
		assertThat(result).bodyJson().extractingPath("$.months[2].consumed").asNumber().isEqualTo(3);
		assertThat(result).bodyJson().extractingPath("$.months[2].discarded").asNumber().isEqualTo(1);
		assertThat(result).bodyJson().extractingPath("$.months[2].expiredDiscarded").asNumber().isEqualTo(1);
		assertThat(result).bodyJson().extractingPath("$.months[2].discardPercent").asNumber().isEqualTo(25);
		// 기록이 없는 달도 0으로 있고, 비율은 비운다
		assertThat(result).bodyJson().extractingPath("$.months[1].spending").asNumber().isEqualTo(0);
		assertThat(result).bodyJson().extractingPath("$.months[1].discardPercent").isNull();
		assertThat(result).bodyJson().extractingPath("$.months[0].spending").asNumber()
			.satisfies(n -> assertThat(new BigDecimal(n.toString())).isEqualByComparingTo("5000"));
	}

	@Test
	void showsSixMonthsByDefaultAndAtMostTwelve() {
		assertThat(mvc.get().uri("/api/stats/monthly").header(HttpHeaders.AUTHORIZATION, bearer(owner)).exchange())
			.bodyJson().extractingPath("$.months").asArray().hasSize(6);
		assertThat(stats(owner, 100)).bodyJson().extractingPath("$.months").asArray().hasSize(12);
	}

	private MvcTestResult stats(Long userId, int months) {
		return mvc.get().uri("/api/stats/monthly?months=" + months).header(HttpHeaders.AUTHORIZATION, bearer(userId)).exchange();
	}

	private Long item(Long userId, String name) throws Exception {
		MvcTestResult result = mvc.post()
			.uri("/api/items")
			.header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name":"%s","category":"ETC","quantity":2,"unit":"PIECE","location":"FRIDGE"}""".formatted(name))
			.exchange();
		assertThat(result).hasStatus(201);
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id")).longValue();
	}

	private void consume(Long userId, String name, int quantity) throws Exception {
		Long id = item(userId, name);
		assertThat(mvc.post()
			.uri("/api/items/" + id + "/consume")
			.header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"quantity\":%d,\"version\":0}".formatted(quantity))
			.exchange()).hasStatusOk();
	}

	private void discard(Long userId, String name, String reason) throws Exception {
		Long id = item(userId, name);
		assertThat(mvc.post()
			.uri("/api/items/" + id + "/discard")
			.header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"reason\":\"%s\",\"version\":0}".formatted(reason))
			.exchange()).hasStatusOk();
	}

	private void receipt(Long userId, LocalDate purchasedOn, String amount) {
		Long householdId = householdService.requireHouseholdId(userId);
		Receipt receipt = new Receipt(householdId, userId, "receipts/test.jpg",
				(UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", ""));
		receipt.startParsing();
		BigDecimal value = new BigDecimal(amount);
		receipt.parsed("동네마트", purchasedOn, value, List.of(
				new ReceiptLine("두부", "두부", ItemCategory.TOFU_BEAN, BigDecimal.ONE, QuantityUnit.PIECE, null, value, false)));
		receipt = receipts.saveAndFlush(receipt);
		receipt.confirm(receipt.getVersion(), userId, clock.instant(), purchasedOn);
		receipts.saveAndFlush(receipt);
	}

}
