package com.fridgebot.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.support.IntegrationTestSupport;
import com.fridgebot.support.RecordingPushSender;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class PushIntegrationTest extends IntegrationTestSupport {

	@Autowired
	HouseholdService householdService;

	@Autowired
	ExpiryAlertService expiryAlertService;

	@Autowired
	PushSubscriptionRepository subscriptions;

	@Autowired
	RecordingPushSender pushSender;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	Clock clock;

	Long owner;

	LocalDate today;

	@BeforeEach
	void setUp() {
		owner = newUser("나");
		householdService.create(owner, "우리 집");
		today = TimeConfig.today(clock);
	}

	@Test
	void vapidPublicKeyIsServed() {
		assertThat(mvc.get().uri("/api/push/vapid-public-key").header(HttpHeaders.AUTHORIZATION, bearer(owner)))
			.bodyJson()
			.extractingPath("$.publicKey")
			.isEqualTo("BCOPUszFrYmPchHm7_3kcQMbkvAp240usJZ7dhX0G3-K9jCnrBfAWH2JXZAv8drQjfWt0AzaY5BLtaUfWaYYwN4");
	}

	@Test
	void subscribeMovesSameBrowserToNewUserAndUnsubscribeOnlyOwn() {
		String endpoint = newEndpoint();
		assertThat(subscribe(owner, endpoint)).hasStatus(HttpStatus.NO_CONTENT);
		// 다시 구독해도 한 줄
		assertThat(subscribe(owner, endpoint)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(subscriptions.findByUserId(owner)).hasSize(1);

		// 같은 브라우저에서 다른 계정으로 로그인해 알림을 켜면 그 계정으로 옮긴다
		Long other = newUser("다른 사람");
		assertThat(subscribe(other, endpoint)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(subscriptions.findByUserId(owner)).isEmpty();
		assertThat(subscriptions.findByUserId(other)).hasSize(1);

		// 남의 구독은 지우지 못한다
		assertThat(unsubscribe(owner, endpoint)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(subscriptions.findByEndpoint(endpoint)).isPresent();
		assertThat(unsubscribe(other, endpoint)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(subscriptions.findByEndpoint(endpoint)).isEmpty();
	}

	@Test
	void subscribeRejectsUnknownHostAndBadKeys() {
		assertThat(post(owner, "/api/push/subscriptions", subscriptionJson("https://evil.example/push", validKey(), auth())))
			.hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("INVALID_PUSH_SUBSCRIPTION");
		assertThat(post(owner, "/api/push/subscriptions", subscriptionJson(newEndpoint(), "AAAA", auth())))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(post(owner, "/api/push/subscriptions", subscriptionJson(newEndpoint(), validKey(), "AAAA")))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(post(owner, "/api/push/subscriptions", "{\"endpoint\":\"" + newEndpoint() + "\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(subscriptions.findByUserId(owner)).isEmpty();
	}

	@Test
	void testPushGoesToMyDevices() {
		assertThat(post(owner, "/api/push/test", "")).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("PUSH_NOT_SUBSCRIBED");

		subscribe(owner, newEndpoint());
		subscribe(owner, newEndpoint());

		assertThat(post(owner, "/api/push/test", "")).bodyJson().extractingPath("$.sent").isEqualTo(2);
		assertThat(pushSender.sentTo(owner)).extracting(s -> s.message().tag()).containsOnly("test");
	}

	@Test
	void dailyAlertGoesToEveryMemberOnceForDueItems() {
		Long member = newUser("가족");
		householdService.join(member, householdService.getMine(owner).inviteCode());
		Long stranger = newUser("남");
		householdService.create(stranger, "남의 집");
		subscribe(owner, newEndpoint());
		subscribe(member, newEndpoint());
		subscribe(stranger, newEndpoint());

		Long tofu = createItem(owner, "두부", today);
		createItem(owner, "우유", today.plusDays(1));
		createItem(owner, "계란", today.plusDays(3));
		createItem(owner, "양파", today.plusDays(4));
		consume(owner, createItem(owner, "다 먹은 요거트", today));
		createItem(stranger, "남의 김치", today);

		expiryAlertService.send(today);

		assertThat(pushSender.sentTo(owner)).singleElement().satisfies(sent -> {
			assertThat(sent.message().title()).isEqualTo("유통기한이 다가오는 재료 3개");
			assertThat(sent.message().body()).isEqualTo("두부 오늘까지 · 우유 내일까지 · 계란 3일 남음");
		});
		assertThat(pushSender.sentTo(member)).extracting(s -> s.message().body())
			.containsExactly("두부 오늘까지 · 우유 내일까지 · 계란 3일 남음");
		assertThat(pushSender.sentTo(stranger)).extracting(s -> s.message().body()).containsExactly("남의 김치 오늘까지");
		assertThat(logs(owner, tofu)).containsExactly("D0:true");

		// 같은 날 다시 돌아도 다시 보내지 않는다
		expiryAlertService.send(today);
		assertThat(pushSender.sentTo(owner)).hasSize(1);

		// 다음 날: 우유는 D0, 양파는 3일 남아 D3로 새로 알린다. 계란(2일 남음)은 D3를 이미 받았고 두부는 지났다
		expiryAlertService.send(today.plusDays(1));
		assertThat(pushSender.sentTo(owner)).extracting(s -> s.message().body())
			.containsExactly("두부 오늘까지 · 우유 내일까지 · 계란 3일 남음", "우유 오늘까지 · 양파 3일 남음");
	}

	@Test
	void usersWithoutSubscriptionAreSkippedAndEndedSubscriptionsRemoved() {
		createItem(owner, "두부", today);
		expiryAlertService.send(today);
		assertThat(pushSender.sentTo(owner)).isEmpty();

		// 나중에 알림을 켜면 그날 다시 돌 때 받는다 (켜기 전에는 기록이 남지 않음)
		String gone = newEndpoint();
		subscribe(owner, gone);
		pushSender.answer(gone, PushSender.Result.GONE);
		String failing = newEndpoint();
		subscribe(owner, failing);
		pushSender.answer(failing, PushSender.Result.FAILED);

		expiryAlertService.send(today);

		assertThat(pushSender.sentTo(owner)).isEmpty();
		assertThat(subscriptions.findByUserId(owner)).extracting(PushSubscription::getEndpoint).containsExactly(failing);
		// 못 받은 것도 기록은 남아 같은 날 다시 보내지 않는다
		assertThat(jdbc.sql("select count(*) from notification_logs where user_id = :u and success = false")
			.param("u", owner)
			.query(Long.class)
			.single()).isEqualTo(1L);
	}

	private Long createItem(Long userId, String name, LocalDate expiresOn) {
		MvcTestResult created = post(userId, "/api/items", """
				{"name":"%s","category":"ETC","quantity":1,"unit":"PIECE","location":"FRIDGE","expiresOn":"%s"}"""
			.formatted(name, expiresOn));
		assertThat(created).hasStatus(HttpStatus.CREATED);
		return ((Number) JsonPath.read(body(created), "$.id")).longValue();
	}

	private void consume(Long userId, Long itemId) {
		assertThat(post(userId, "/api/items/" + itemId + "/consume", "{\"version\":0,\"quantity\":1}"))
			.bodyJson()
			.extractingPath("$.status")
			.isEqualTo("CONSUMED");
	}

	private java.util.List<String> logs(Long userId, Long itemId) {
		return jdbc.sql("select stage || ':' || success from notification_logs where user_id = :u and item_id = :i")
			.param("u", userId)
			.param("i", itemId)
			.query(String.class)
			.list();
	}

	private MvcTestResult subscribe(Long userId, String endpoint) {
		return post(userId, "/api/push/subscriptions", subscriptionJson(endpoint, validKey(), auth()));
	}

	private MvcTestResult unsubscribe(Long userId, String endpoint) {
		return mvc.delete().uri("/api/push/subscriptions").header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.contentType(MediaType.APPLICATION_JSON).content("{\"endpoint\":\"" + endpoint + "\"}").exchange();
	}

	private MvcTestResult post(Long userId, String uri, String json) {
		return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	private static String subscriptionJson(String endpoint, String p256dh, String auth) {
		return """
				{"endpoint":"%s","expirationTime":null,"keys":{"p256dh":"%s","auth":"%s"}}""".formatted(endpoint, p256dh, auth);
	}

	private static String newEndpoint() {
		return "https://fcm.googleapis.com/fcm/send/" + UUID.randomUUID();
	}

	private static String validKey() {
		return WebPushCrypto.base64Url(WebPushCrypto.rawPublic((ECPublicKey) WebPushCrypto.newKeyPair().getPublic()));
	}

	private static String auth() {
		byte[] auth = new byte[16];
		new SecureRandom().nextBytes(auth);
		return WebPushCrypto.base64Url(auth);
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
