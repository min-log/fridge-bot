package com.fridgebot.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.support.IntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class InventoryIntegrationTest extends IntegrationTestSupport {

	@Autowired
	HouseholdService householdService;

	@Autowired
	java.time.Clock clock;

	Long owner;

	LocalDate today;

	@BeforeEach
	void setUp() {
		owner = newUser("나");
		householdService.create(owner, "내 냉장고");
		today = TimeConfig.today(clock);
	}

	@Test
	void createUsesShelfLifeDefaultWhenExpiryMissing() {
		MvcTestResult created = create(owner, """
				{"name":"두부","category":"TOFU_BEAN","quantity":1,"unit":"PIECE","location":"FRIDGE"}""");

		assertThat(created).hasStatus(HttpStatus.CREATED);
		// 시드 데이터: TOFU_BEAN / FRIDGE = 5일
		assertThat(created).bodyJson().extractingPath("$.expiresOn").isEqualTo(today.plusDays(5).toString());
		assertThat(created).bodyJson().extractingPath("$.expiresOnEstimated").isEqualTo(true);
		assertThat(created).bodyJson().extractingPath("$.daysLeft").isEqualTo(5);
	}

	@Test
	void itemNameShelfLifeOverridesCategoryDefault() {
		// 라면은 가공식품(실온 3일)이지만 이름별 일수(실온 180일)를 먼저 쓴다. 띄어쓰기는 무시
		MvcTestResult created = create(owner, """
				{"name":"라 면","category":"PROCESSED","quantity":5,"unit":"PIECE","location":"PANTRY"}""");

		assertThat(created).bodyJson().extractingPath("$.expiresOn").isEqualTo(today.plusDays(180).toString());
		assertThat(created).bodyJson().extractingPath("$.expiresOnEstimated").isEqualTo(true);
	}

	@Test
	void bulkCreateAddsAllWithEstimatedExpiryOrNothing() {
		MvcTestResult created = post(owner, "/api/items/bulk", """
				{"items":[
				  {"name":"양파","category":"VEGETABLE","quantity":1,"unit":"PIECE","location":"PANTRY"},
				  {"name":"두부","category":"TOFU_BEAN","quantity":1,"unit":"PIECE","location":"FRIDGE"}]}""");

		assertThat(created).hasStatus(HttpStatus.CREATED);
		assertThat(created).bodyJson().extractingPath("$[*].expiresOn").asArray()
			.containsExactly(today.plusDays(30).toString(), today.plusDays(5).toString());
		assertThat(created).bodyJson().extractingPath("$[*].expiresOnEstimated").asArray().containsOnly(true);

		// 하나라도 잘못되면(미래 구매일) 앞의 재료도 담지 않는다
		MvcTestResult failed = post(owner, "/api/items/bulk", """
				{"items":[
				  {"name":"우유","category":"DAIRY","quantity":1,"unit":"PIECE","location":"FRIDGE"},
				  {"name":"계란","category":"EGG","quantity":1,"unit":"PIECE","location":"FRIDGE","purchasedOn":"%s"}]}""".formatted(today.plusDays(1)));
		assertThat(failed).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(get(owner, "/api/items")).bodyJson().extractingPath("$[*].name").asArray()
			.containsExactlyInAnyOrder("양파", "두부");
		assertThat(post(owner, "/api/items/bulk", "{\"items\":[]}")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void sameItemWithSameExpiryAddsQuantityInsteadOfNewRow() {
		String tofu = """
				{"name":"두부","category":"TOFU_BEAN","quantity":1,"unit":"PIECE","location":"FRIDGE"}""";
		String id = idOf(create(owner, tofu));

		// 추정 날짜가 같으니 합쳐진다. 한 번에 두 번 담아도 한 줄로 돌려준다
		MvcTestResult again = post(owner, "/api/items/bulk", "{\"items\":[" + tofu + "," + tofu + "]}");
		assertThat(again).bodyJson().extractingPath("$[*].id").asArray().containsExactly(Integer.valueOf(id));
		assertThat(again).bodyJson().extractingPath("$[0].quantity").isEqualTo(3.0);

		// 유통기한이나 보관 위치가 다르면 따로 둔다 (공백은 떼고 비교)
		create(owner, """
				{"name":"두부","category":"TOFU_BEAN","quantity":1,"unit":"PIECE","location":"FRIDGE","expiresOn":"%s"}"""
			.formatted(today.plusDays(9)));
		create(owner, """
				{"name":" 두부 ","category":"TOFU_BEAN","quantity":1,"unit":"PIECE","location":"FREEZER"}""");
		assertThat(get(owner, "/api/items")).bodyJson().extractingPath("$[*].quantity").asArray()
			.containsExactlyInAnyOrder(3.0, 1.0, 1.0);
		assertThat(get(owner, "/api/items/" + id + "/events")).bodyJson().extractingPath("$[*].type").asArray()
			.containsExactly("ADD", "ADD", "ADD");
	}

	@Test
	void estimatesExpiryForTheFormBeforeCreating() {
		assertThat(get(owner, "/api/items/expiry-estimate?name=양파&category=VEGETABLE&location=PANTRY")).bodyJson()
			.isEqualTo("{\"expiresOn\":\"" + today.plusDays(30) + "\",\"days\":30}");
		// 이름별 일수가 없으면 카테고리 기본값 (VEGETABLE / FRIDGE = 5일)
		assertThat(get(owner, "/api/items/expiry-estimate?name=깻잎&category=VEGETABLE&location=FRIDGE")).bodyJson()
			.extractingPath("$.days").isEqualTo(5);
		assertThat(get(owner, "/api/items/expiry-estimate?category=VEGETABLE")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void listsActiveItemsByExpiryWithFilters() {
		create(owner, item("우유", "DAIRY", "FRIDGE", today.plusDays(2)));
		create(owner, item("만두", "FROZEN_FOOD", "FREEZER", today.plusDays(60)));
		create(owner, item("상추", "VEGETABLE", "FRIDGE", today.plusDays(1)));

		assertThat(get(owner, "/api/items")).bodyJson().extractingPath("$[*].name").asArray()
			.containsExactly("상추", "우유", "만두");
		assertThat(get(owner, "/api/items?location=FREEZER")).bodyJson().extractingPath("$[*].name").asArray()
			.containsExactly("만두");
		assertThat(get(owner, "/api/items?expiringWithinDays=3")).bodyJson().extractingPath("$[*].name").asArray()
			.containsExactly("상추", "우유");
	}

	@Test
	void consumeDiscardAndDeleteAreRecordedAsEvents() {
		String id = idOf(create(owner, item("계란", "EGG", "FRIDGE", today.plusDays(10))));

		MvcTestResult consumed = post(owner, "/api/items/" + id + "/consume", "{\"quantity\":4,\"version\":0}");
		assertThat(consumed).hasStatusOk().bodyJson().extractingPath("$.quantity").isEqualTo(6.0);
		int version = JsonPath.read(body(consumed), "$.version");

		assertThat(post(owner, "/api/items/" + id + "/discard",
				"{\"reason\":\"SPOILED\",\"version\":" + version + "}"))
			.hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("DISCARDED");

		assertThat(get(owner, "/api/items/" + id + "/events")).bodyJson()
			.extractingPath("$[*].type").asArray().containsExactly("ADD", "CONSUME", "DISCARD");
		assertThat(get(owner, "/api/items?status=DISCARDED")).bodyJson()
			.extractingPath("$[*].name").asArray().contains("계란");
	}

	@Test
	void deletedItemDisappearsButIsNotCountedAsDiscard() {
		String id = idOf(create(owner, item("잘못입력", "ETC", "PANTRY", null)));

		assertThat(mvc.delete().uri("/api/items/" + id + "?version=0").header(HttpHeaders.AUTHORIZATION, bearer(owner)))
			.hasStatus(HttpStatus.NO_CONTENT);

		assertThat(get(owner, "/api/items/" + id)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(get(owner, "/api/items?status=DISCARDED")).bodyJson().extractingPath("$[*].name").asArray()
			.doesNotContain("잘못입력");
	}

	@Test
	void staleVersionGetsConflictWithCurrentState() {
		String id = idOf(create(owner, item("계란", "EGG", "FRIDGE", null)));
		post(owner, "/api/items/" + id + "/consume", "{\"quantity\":1,\"version\":0}");

		// 다른 기기에서 version 0을 들고 있던 화면이 다시 사용 처리
		MvcTestResult stale = post(owner, "/api/items/" + id + "/consume", "{\"quantity\":1,\"version\":0}");

		assertThat(stale).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("VERSION_CONFLICT");
		assertThat(stale).bodyJson().extractingPath("$.current.quantity").isEqualTo(9.0);
		assertThat(stale).bodyJson().extractingPath("$.current.version").isEqualTo(1);
	}

	@Test
	void concurrentConsumeWithSameVersionLetsOnlyOneSucceed() throws Exception {
		String id = idOf(create(owner, item("계란", "EGG", "FRIDGE", null)));
		String token = bearer(owner);
		CountDownLatch start = new CountDownLatch(1);
		Callable<Integer> consume = () -> {
			start.await();
			return mvc.post().uri("/api/items/" + id + "/consume").header(HttpHeaders.AUTHORIZATION, token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1,\"version\":0}")
				.exchange().getResponse().getStatus();
		};

		ExecutorService pool = Executors.newFixedThreadPool(2);
		List<Future<Integer>> results = new ArrayList<>();
		results.add(pool.submit(consume));
		results.add(pool.submit(consume));
		start.countDown();
		List<Integer> statuses = new ArrayList<>();
		for (Future<Integer> f : results) {
			statuses.add(f.get());
		}
		pool.shutdown();

		assertThat(statuses).containsExactlyInAnyOrder(200, 409);
		assertThat(get(owner, "/api/items/" + id)).bodyJson().extractingPath("$.quantity").isEqualTo(9.0);
		assertThat(get(owner, "/api/items/" + id + "/events")).bodyJson()
			.extractingPath("$[*].type").asArray().containsExactly("ADD", "CONSUME");
	}

	@Test
	void householdMembersShareItemsButOtherHouseholdsCannotSee() {
		String id = idOf(create(owner, item("김치", "SIDE_DISH", "FRIDGE", null)));
		Long family = newUser("가족");
		String code = householdService.getMine(owner).inviteCode();
		householdService.join(family, code);
		Long stranger = newUser("남");
		householdService.create(stranger, "남의 냉장고");

		assertThat(get(family, "/api/items/" + id)).hasStatusOk();
		assertThat(get(stranger, "/api/items/" + id)).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson().extractingPath("$.code").isEqualTo("ITEM_NOT_FOUND");
		assertThat(post(stranger, "/api/items/" + id + "/consume", "{\"quantity\":1,\"version\":0}"))
			.hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void rejectsInvalidInput() {
		assertThat(create(owner, """
				{"name":"계란","category":"EGG","quantity":1,"unit":"EA","location":"FRIDGE"}"""))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(create(owner, """
				{"name":"계란","category":"EGG","quantity":0,"unit":"PIECE","location":"FRIDGE"}"""))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(create(owner, item("미래", "ETC", "FRIDGE", null).replace("}",
				",\"purchasedOn\":\"" + today.plusDays(1) + "\"}")))
			.hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.code").isEqualTo("INVALID_PURCHASE_DATE");
		assertThat(post(owner, "/api/items/999999999/consume", "{\"quantity\":1,\"version\":0}"))
			.hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void userWithoutHouseholdGetsNotFound() {
		Long loner = newUser("가구없음");

		assertThat(get(loner, "/api/items")).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson().extractingPath("$.code").isEqualTo("NOT_IN_HOUSEHOLD");
	}

	private static String item(String name, String category, String location, LocalDate expiresOn) {
		return "{\"name\":\"%s\",\"category\":\"%s\",\"quantity\":10,\"unit\":\"PIECE\",\"location\":\"%s\"%s}"
			.formatted(name, category, location, expiresOn == null ? "" : ",\"expiresOn\":\"" + expiresOn + "\"");
	}

	private MvcTestResult create(Long userId, String json) {
		return post(userId, "/api/items", json);
	}

	private MvcTestResult post(Long userId, String uri, String json) {
		return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	private MvcTestResult get(Long userId, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(userId)).exchange();
	}

	private static String idOf(MvcTestResult result) {
		return String.valueOf((Integer) JsonPath.read(body(result), "$.id"));
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

}
