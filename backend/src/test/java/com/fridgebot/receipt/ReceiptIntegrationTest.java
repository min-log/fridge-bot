package com.fridgebot.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.RateLimitException;
import com.fridgebot.ai.AiUsageLog;
import com.fridgebot.ai.AiUsageLogRepository;
import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.support.IntegrationTestSupport;
import com.fridgebot.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ReceiptIntegrationTest extends IntegrationTestSupport {

	@Autowired
	HouseholdService householdService;

	@Autowired
	StubChatModel ai;

	@Autowired
	AiUsageLogRepository usageLogs;

	@Autowired
	StringRedisTemplate redis;

	@Autowired
	java.time.Clock clock;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	ReceiptService receiptService;

	@Autowired
	ReceiptProperties receiptProperties;

	Long owner;

	Long householdId;

	@BeforeEach
	void setUp() {
		ai.reset();
		owner = newUser("나");
		householdService.create(owner, "내 냉장고");
		householdId = householdService.requireHouseholdId(owner);
	}

	@Test
	void uploadReturns202AndRecognizesInBackground() {
		MvcTestResult uploaded = upload(owner, jpeg());

		assertThat(uploaded).hasStatus(HttpStatus.ACCEPTED);
		assertThat(uploaded).bodyJson().extractingPath("$.status").isEqualTo("UPLOADED");
		String id = idOf(uploaded);

		MvcTestResult parsed = awaitStatus(owner, id, "PARSED");
		assertThat(parsed).bodyJson().extractingPath("$.storeName").isEqualTo("동네마트");
		assertThat(parsed).bodyJson().extractingPath("$.purchasedOn").isEqualTo("2026-12-01");
		assertThat(parsed).bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("우유", "두부", "봉투");
		assertThat(parsed).bodyJson().extractingPath("$.items[*].excluded").asArray().containsExactly(false, false, true);
		assertThat(parsed).bodyJson().extractingPath("$.itemsTotal").isEqualTo(7300.0);
		assertThat(parsed).bodyJson().extractingPath("$.totalMismatch").isEqualTo(false);

		Prompt prompt = ai.prompts().getFirst();
		assertThat(((AnthropicChatOptions) prompt.getOptions()).getModel()).isEqualTo("claude-haiku-5-5");
		assertThat(((UserMessage) prompt.getInstructions().get(1)).getMedia()).singleElement()
			.satisfies(media -> assertThat(media.getMimeType()).hasToString("image/jpeg"));

		assertThat(usageLogs.findByHouseholdIdOrderByIdAsc(householdId)).singleElement().satisfies(log -> {
			assertThat(log.isSuccess()).isTrue();
			assertThat(log.getUserId()).isEqualTo(owner);
			assertThat(log.getCostUsd()).isEqualByComparingTo("0.00035"); // Haiku: 입력 1500 × $0.10 + 출력 400 × $0.50 (100만 토큰당)
		});
	}

	@Test
	void retriesServerErrorAndRateLimitThenSucceeds() {
		ai.thenThrow(InternalServerException.builder()
			.statusCode(529)
			.headers(Headers.builder().build())
			.body(JsonValue.from("overloaded"))
			.build())
			.thenThrow(RateLimitException.builder().headers(Headers.builder().build()).body(JsonValue.from("")).build())
			.thenReturn(StubChatModel.DEFAULT_RECEIPT);

		awaitStatus(owner, idOf(upload(owner, jpeg())), "PARSED");

		assertThat(ai.prompts()).hasSize(3);
		assertThat(usageLogs.findByHouseholdIdOrderByIdAsc(householdId)).singleElement()
			.extracting(AiUsageLog::isSuccess)
			.isEqualTo(true);
	}

	@Test
	void badRequestFailsWithoutRetry() {
		ai.thenThrow(BadRequestException.builder()
			.headers(Headers.builder().build())
			.body(JsonValue.from("image too large"))
			.build());

		MvcTestResult failed = awaitStatus(owner, idOf(upload(owner, jpeg())), "FAILED");

		assertThat(failed).bodyJson().extractingPath("$.failureReason").isEqualTo("AI_REJECTED");
		assertThat(ai.prompts()).hasSize(1);
		assertThat(usageLogs.findByHouseholdIdOrderByIdAsc(householdId)).singleElement()
			.extracting(AiUsageLog::getErrorCode)
			.isEqualTo("AI_REJECTED");
	}

	@Test
	void brokenJsonFailsAndRetrySucceeds() {
		ai.thenReturn("영수증을 읽었어요! {\"items\": [");
		String id = idOf(upload(owner, jpeg()));

		assertThat(awaitStatus(owner, id, "FAILED")).bodyJson().extractingPath("$.failureReason")
			.isEqualTo("PARSE_FAILED");

		MvcTestResult retried = post(owner, "/api/receipts/" + id + "/retry", null);
		assertThat(retried).hasStatus(HttpStatus.ACCEPTED);
		awaitStatus(owner, id, "PARSED");

		assertThat(post(owner, "/api/receipts/" + id + "/retry", null)).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("RECEIPT_NOT_RETRYABLE");
	}

	@Test
	void compactOutputGetsCategoryAndFoodFromIngredientList() {
		// 로컬 모델처럼 분류·식품 여부 없이 읽기만 한 답 (ADR 0024)
		ai.thenReturn("""
				{"storeName":"가짜마트","purchasedOn":"2026-12-01","totalAmount":6090,"items":[
				 {"rawName":"깐마늘 200g","name":"깐마늘","quantity":1,"unit":"PIECE","amount":3200},
				 {"rawName":"계란 특란 15구","name":"계란","quantity":1,"unit":"PIECE","amount":2400},
				 {"rawName":"종량제봉투 20L","name":"봉투","quantity":1,"unit":"PIECE","amount":490}]}""");

		String body = body(awaitStatus(owner, idOf(upload(owner, jpeg())), "PARSED"));

		assertThat(JsonPath.<List<String>>read(body, "$.items[*].category")).containsExactly("VEGETABLE", "EGG", "ETC");
		assertThat(JsonPath.<List<Boolean>>read(body, "$.items[*].excluded")).containsExactly(false, false, true);
	}

	@Test
	void receiptWithoutReadableItemsFails() {
		ai.thenReturn("""
				{"storeName":null,"purchasedOn":null,"totalAmount":null,"items":[]}""");

		assertThat(awaitStatus(owner, idOf(upload(owner, jpeg())), "FAILED")).bodyJson()
			.extractingPath("$.failureReason")
			.isEqualTo("NO_ITEMS");
	}

	@Test
	void sameImageCannotBeUploadedTwice() {
		byte[] image = jpeg();
		String id = idOf(upload(owner, image));
		awaitStatus(owner, id, "PARSED");

		MvcTestResult again = upload(owner, image);

		assertThat(again).hasStatus(HttpStatus.CONFLICT);
		assertThat(again).bodyJson().extractingPath("$.code").isEqualTo("DUPLICATE_RECEIPT");
		assertThat(again).bodyJson().extractingPath("$.receiptId").isEqualTo(Integer.parseInt(id));
		assertThat(ai.prompts()).hasSize(1);
	}

	@Test
	void leavingWhileReadingCancelsAndStopsTheAiCall() throws InterruptedException {
		CountDownLatch interrupted = new CountDownLatch(1);
		ai.thenHangUntilInterrupted(interrupted);
		String id = idOf(upload(owner, jpeg()));
		await().atMost(Duration.ofSeconds(10)).until(() -> ai.prompts().size() == 1);

		assertThat(post(owner, "/api/receipts/" + id + "/cancel", null)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(interrupted.await(5, TimeUnit.SECONDS)).as("AI 호출이 끊긴다").isTrue();
		await().atMost(Duration.ofSeconds(5))
			.until(() -> usageLogs.findByHouseholdIdOrderByIdAsc(householdId).size() == 1);
		assertThat(usageLogs.findByHouseholdIdOrderByIdAsc(householdId)).singleElement()
			.extracting(AiUsageLog::getErrorCode)
			.isEqualTo("AI_CANCELLED");
		assertThat(ai.prompts()).as("멈춘 호출은 다시 시도하지 않는다").hasSize(1);
		assertThat(get(owner, "/api/receipts/" + id)).bodyJson()
			.extractingPath("$.failureReason")
			.isEqualTo("CANCELLED");

		// 다시 읽기를 누르면 처음부터 읽는다
		assertThat(post(owner, "/api/receipts/" + id + "/retry", null)).hasStatus(HttpStatus.ACCEPTED);
		awaitStatus(owner, id, "PARSED");
	}

	@Test
	void cancelAfterReadingChangesNothing() {
		String id = idOf(upload(owner, jpeg()));
		awaitStatus(owner, id, "PARSED");

		assertThat(post(owner, "/api/receipts/" + id + "/cancel", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(get(owner, "/api/receipts/" + id)).bodyJson().extractingPath("$.status").isEqualTo("PARSED");
	}

	@Test
	void otherHouseholdCannotSeeOrChangeReceipt() {
		String id = idOf(upload(owner, jpeg()));
		awaitStatus(owner, id, "PARSED");
		Long stranger = newUser("남");
		householdService.create(stranger, "남의 냉장고");

		assertThat(get(stranger, "/api/receipts/" + id)).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("RECEIPT_NOT_FOUND");
		assertThat(post(stranger, "/api/receipts/" + id + "/retry", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(post(stranger, "/api/receipts/" + id + "/cancel", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(put(stranger, "/api/receipts/" + id + "/items", editBody(0))).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(get(stranger, "/api/receipts")).bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void rejectsEmptyUnsupportedAndOversizedImages() {
		assertThat(upload(owner, new byte[0])).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("IMAGE_REQUIRED");
		assertThat(upload(owner, "....ftypheic".getBytes(StandardCharsets.US_ASCII)))
			.hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("UNSUPPORTED_IMAGE_TYPE");
		byte[] oversized = new byte[(int) ReceiptService.MAX_IMAGE_BYTES + 1];
		oversized[0] = (byte) 0xFF;
		oversized[1] = (byte) 0xD8;
		oversized[2] = (byte) 0xFF;
		assertThat(upload(owner, oversized)).hasStatus(HttpStatus.CONTENT_TOO_LARGE)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("IMAGE_TOO_LARGE");
	}

	@Test
	void dailyLimitReturns429() {
		redis.opsForValue().set("ai:daily:RECEIPT:" + owner + ":" + TimeConfig.today(clock), "20");

		MvcTestResult limited = upload(owner, jpeg());

		assertThat(limited).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
		assertThat(limited).bodyJson().extractingPath("$.code").isEqualTo("AI_DAILY_LIMIT");
		assertThat(get(owner, "/api/receipts")).bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void editReplacesItemsWithOptimisticLock() {
		String id = idOf(upload(owner, jpeg()));
		int version = JsonPath.read(body(awaitStatus(owner, id, "PARSED")), "$.version");

		MvcTestResult edited = put(owner, "/api/receipts/" + id + "/items", editBody(version));

		assertThat(edited).hasStatus(HttpStatus.OK);
		assertThat(edited).bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("우유", "계란");
		assertThat(edited).bodyJson().extractingPath("$.items[1].rawName").isEqualTo("계란");
		assertThat(edited).bodyJson().extractingPath("$.version").isEqualTo(version + 1);
		assertThat(edited).bodyJson().extractingPath("$.totalMismatch").isEqualTo(true);
		assertThat(edited).bodyJson().extractingPath("$.editedAt").isNotNull();
		assertThat(get(owner, "/api/receipts/" + id)).bodyJson().extractingPath("$.items[*].name").asArray()
			.containsExactly("우유", "계란");

		MvcTestResult stale = put(owner, "/api/receipts/" + id + "/items", editBody(version));
		assertThat(stale).hasStatus(HttpStatus.CONFLICT);
		assertThat(stale).bodyJson().extractingPath("$.code").isEqualTo("VERSION_CONFLICT");
		assertThat(stale).bodyJson().extractingPath("$.current.version").isEqualTo(version + 1);

		assertThat(put(owner, "/api/receipts/" + id + "/items", """
				{"version":%d,"items":[{"name":"우유","category":"DAIRY","quantity":0,"unit":"PIECE","amount":2800,"excluded":false}]}"""
			.formatted(version + 1))).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void listsReceiptsOfMonth() {
		String id = idOf(upload(owner, jpeg()));
		awaitStatus(owner, id, "PARSED");

		assertThat(get(owner, "/api/receipts?month=" + YearMonth.from(TimeConfig.today(clock)))).bodyJson()
			.extractingPath("$[*].itemCount")
			.asArray()
			.containsExactly(3);
		assertThat(get(owner, "/api/receipts?month=2020-01")).bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void deletesImagesAfterRetentionButKeepsResult() throws Exception {
		String id = idOf(upload(owner, jpeg()));
		awaitStatus(owner, id, "PARSED");
		String path = jdbc.queryForObject("select image_path from receipts where id = ?", String.class, Long.valueOf(id));
		Path file = receiptProperties.uploadDir().resolve(path);
		assertThat(file).exists();
		jdbc.update("update receipts set created_at = now() - interval '91 days' where id = ?", Long.valueOf(id));

		receiptService.deleteExpiredImages();

		assertThat(file).doesNotExist();
		assertThat(jdbc.queryForObject("select image_path from receipts where id = ?", String.class, Long.valueOf(id)))
			.isNull();
		assertThat(get(owner, "/api/receipts/" + id)).bodyJson().extractingPath("$.items").asArray().hasSize(3);
	}

	@Test
	void confirmAddsItemsWithReceiptDateOnceAndKeepsLink() {
		String id = idOf(upload(owner, jpeg()));
		int version = JsonPath.read(body(awaitStatus(owner, id, "PARSED")), "$.version");
		String confirm = """
				{"version":%d,"items":[
				  {"name":"우유","category":"DAIRY","quantity":2,"unit":"PIECE","location":"FRIDGE"},
				  {"name":"두부","category":"TOFU_BEAN","quantity":1,"unit":"PIECE","location":"FREEZER","expiresOn":"2027-01-15"}
				]}""".formatted(version);

		MvcTestResult confirmed = post(owner, "/api/receipts/" + id + "/confirm", confirm);

		assertThat(confirmed).hasStatus(HttpStatus.OK);
		assertThat(confirmed).bodyJson().extractingPath("$.receipt.status").isEqualTo("CONFIRMED");
		assertThat(confirmed).bodyJson().extractingPath("$.receipt.confirmedAt").isNotNull();
		assertThat(confirmed).bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("우유", "두부");
		assertThat(confirmed).bodyJson().extractingPath("$.items[*].purchasedOn").asArray()
			.containsOnly("2026-12-01");
		// 우유: 영수증 구매일(12/1) + 유제품 냉장 7일. 두부: 직접 고른 날짜
		assertThat(confirmed).bodyJson().extractingPath("$.items[0].expiresOn").isEqualTo("2026-12-08");
		assertThat(confirmed).bodyJson().extractingPath("$.items[1].expiresOn").isEqualTo("2027-01-15");
		assertThat(jdbc.queryForObject("select count(*) from inventory_events where receipt_id = ?", Integer.class,
				Long.valueOf(id))).isEqualTo(2);

		MvcTestResult again = post(owner, "/api/receipts/" + id + "/confirm", confirm);
		assertThat(again).as("다시 확정해도 결과가 같고 재고는 늘지 않는다").hasStatus(HttpStatus.OK);
		assertThat(again).bodyJson().extractingPath("$.items[*].quantity").asArray().containsExactly(2.0, 1.0);
		assertThat(get(owner, "/api/items")).bodyJson().extractingPath("$").asArray().hasSize(2);

		assertThat(put(owner, "/api/receipts/" + id + "/items", editBody(version + 1))).as("확정 뒤에는 고칠 수 없음")
			.hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void confirmMergedIntoExistingItemStillRemembersReceipt() {
		assertThat(post(owner, "/api/items", """
				{"name":"우유","category":"DAIRY","quantity":1,"unit":"PIECE","location":"FRIDGE",
				 "purchasedOn":"2026-12-01"}""")).hasStatus(HttpStatus.CREATED);
		String id = idOf(upload(owner, jpeg()));
		int version = JsonPath.read(body(awaitStatus(owner, id, "PARSED")), "$.version");
		String confirm = """
				{"version":%d,"items":[{"name":"우유","category":"DAIRY","quantity":2,"unit":"PIECE","location":"FRIDGE"}]}"""
			.formatted(version);

		assertThat(post(owner, "/api/receipts/" + id + "/confirm", confirm)).bodyJson()
			.extractingPath("$.items[0].quantity")
			.isEqualTo(3.0);
		assertThat(post(owner, "/api/receipts/" + id + "/confirm", confirm)).as("합쳐진 재고도 다시 돌려준다")
			.bodyJson()
			.extractingPath("$.items[0].quantity")
			.isEqualTo(3.0);
		assertThat(get(owner, "/api/items")).bodyJson().extractingPath("$").asArray().hasSize(1);
	}

	@Test
	void confirmRejectsStaleVersionUnparsedOtherHouseholdAndRollsBackOnBadItem() {
		String id = idOf(upload(owner, jpeg()));
		int version = JsonPath.read(body(awaitStatus(owner, id, "PARSED")), "$.version");
		assertThat(put(owner, "/api/receipts/" + id + "/items", editBody(version))).hasStatus(HttpStatus.OK);

		MvcTestResult stale = post(owner, "/api/receipts/" + id + "/confirm", """
				{"version":%d,"items":[]}""".formatted(version));
		assertThat(stale).hasStatus(HttpStatus.CONFLICT);
		assertThat(stale).bodyJson().extractingPath("$.code").isEqualTo("VERSION_CONFLICT");
		assertThat(stale).bodyJson().extractingPath("$.current.version").isEqualTo(version + 1);

		Long stranger = newUser("남");
		householdService.create(stranger, "남의 냉장고");
		assertThat(post(stranger, "/api/receipts/" + id + "/confirm", """
				{"version":%d,"items":[]}""".formatted(version + 1))).hasStatus(HttpStatus.NOT_FOUND);

		// 재고 하나가 잘못되면(오늘 이후 구매일) 영수증도 확정되지 않는다
		jdbc.update("update receipts set purchased_on = current_date + 3 where id = ?", Long.valueOf(id));
		assertThat(post(owner, "/api/receipts/" + id + "/confirm", """
				{"version":%d,"items":[{"name":"우유","category":"DAIRY","quantity":1,"unit":"PIECE","location":"FRIDGE"}]}"""
			.formatted(version + 1))).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(get(owner, "/api/receipts/" + id)).bodyJson().extractingPath("$.status").isEqualTo("PARSED");
		assertThat(get(owner, "/api/items")).bodyJson().extractingPath("$").asArray().isEmpty();

		ai.thenReturn("{\"items\": [");
		String failed = idOf(upload(owner, jpeg()));
		awaitStatus(owner, failed, "FAILED");
		assertThat(post(owner, "/api/receipts/" + failed + "/confirm", """
				{"version":0,"items":[]}""")).bodyJson().extractingPath("$.code").isEqualTo("RECEIPT_NOT_CONFIRMABLE");
	}

	@Test
	void confirmWithoutItemsRecordsOnlySpending() {
		String id = idOf(upload(owner, jpeg()));
		int version = JsonPath.read(body(awaitStatus(owner, id, "PARSED")), "$.version");

		MvcTestResult confirmed = post(owner, "/api/receipts/" + id + "/confirm", """
				{"version":%d,"items":[]}""".formatted(version));

		assertThat(confirmed).bodyJson().extractingPath("$.receipt.status").isEqualTo("CONFIRMED");
		assertThat(confirmed).bodyJson().extractingPath("$.items").asArray().isEmpty();
	}

	@Test
	void spendingCountsConfirmedReceiptsByPurchaseMonth() {
		String november = confirmedReceipt();
		jdbc.update("update receipts set purchased_on = date '2026-11-20', total_amount = 5000 where id = ?",
				Long.valueOf(november));
		confirmedReceipt();
		String notConfirmed = idOf(upload(owner, jpeg()));
		awaitStatus(owner, notConfirmed, "PARSED");

		MvcTestResult december = get(owner, "/api/spending?month=2026-12");

		assertThat(december).hasStatus(HttpStatus.OK);
		assertThat(december).bodyJson().extractingPath("$.month").isEqualTo("2026-12");
		assertThat(december).bodyJson().extractingPath("$.total").as("확정한 영수증만").isEqualTo(7300.0);
		assertThat(december).bodyJson().extractingPath("$.previousTotal").isEqualTo(5000.0);
		assertThat(december).bodyJson().extractingPath("$.changePercent").isEqualTo(46);
		assertThat(december).bodyJson().extractingPath("$.categories[*].category").asArray()
			.containsExactly("TOFU_BEAN", "DAIRY", "ETC");
		assertThat(december).bodyJson().extractingPath("$.receipts[*].storeName").asArray().containsExactly("동네마트");

		Long stranger = newUser("남");
		householdService.create(stranger, "남의 냉장고");
		assertThat(get(stranger, "/api/spending?month=2026-12")).bodyJson().extractingPath("$.receipts").asArray().isEmpty();
	}

	/** 기본 영수증(2026-12-01, 합계 7300)을 올려 재료 없이 확정한다 */
	String confirmedReceipt() {
		String id = idOf(upload(owner, jpeg()));
		int version = JsonPath.read(body(awaitStatus(owner, id, "PARSED")), "$.version");
		assertThat(post(owner, "/api/receipts/" + id + "/confirm", """
				{"version":%d,"items":[]}""".formatted(version))).hasStatus(HttpStatus.OK);
		return id;
	}

	static String editBody(long version) {
		return """
				{"version":%d,"storeName":"동네마트","purchasedOn":"2026-12-01","totalAmount":7300,
				 "items":[
				  {"rawName":"서울우유 1L","name":"우유","category":"DAIRY","quantity":1,"unit":"PIECE","amount":2800,"excluded":false},
				  {"name":"계란","category":"EGG","quantity":10,"unit":"PIECE","unitPrice":null,"amount":3500,"excluded":false}
				 ]}""".formatted(version);
	}

	/** JPEG 머리 + 테스트마다 다른 내용 (같은 가구에서 해시가 겹치지 않게) */
	static byte[] jpeg() {
		byte[] body = UUID.randomUUID().toString().getBytes(StandardCharsets.US_ASCII);
		byte[] bytes = new byte[body.length + 3];
		bytes[0] = (byte) 0xFF;
		bytes[1] = (byte) 0xD8;
		bytes[2] = (byte) 0xFF;
		System.arraycopy(body, 0, bytes, 3, body.length);
		return bytes;
	}

	MvcTestResult upload(Long userId, byte[] bytes) {
		return mvc.post()
			.uri("/api/receipts")
			.multipart()
			.file(new MockMultipartFile("image", "receipt.jpg", MediaType.IMAGE_JPEG_VALUE, bytes))
			.header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.exchange();
	}

	static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

	MvcTestResult awaitStatus(Long userId, String id, String status) {
		await().atMost(Duration.ofSeconds(10))
			.pollInterval(Duration.ofMillis(50))
			.until(() -> status.equals(JsonPath.read(body(get(userId, "/api/receipts/" + id)), "$.status")));
		return get(userId, "/api/receipts/" + id);
	}

	MvcTestResult get(Long userId, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(userId)).exchange();
	}

	MvcTestResult post(Long userId, String uri, String body) {
		var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(userId));
		if (body != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return request.exchange();
	}

	MvcTestResult put(Long userId, String uri, String body) {
		return mvc.put()
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	static String idOf(MvcTestResult result) {
		return String.valueOf((Integer) JsonPath.read(body(result), "$.id"));
	}

}
