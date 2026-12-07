package com.fridgebot.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

/** 푸시 서비스 대신 로컬 HTTP 서버로 보내 요청 헤더·암호화 본문·응답 처리를 확인한다 */
class WebPushSenderTest {

	static final String PUBLIC = "BCOPUszFrYmPchHm7_3kcQMbkvAp240usJZ7dhX0G3-K9jCnrBfAWH2JXZAv8drQjfWt0AzaY5BLtaUfWaYYwN4";

	static final String PRIVATE = "QiVphBZyCSxZ6_rMAqg80ykkzRGveT1NFvDcVeOHxfA"; // gitleaks:allow

	static final Instant NOW = Instant.parse("2026-12-06T00:00:00Z");

	HttpServer server;

	final Map<String, String> headers = new ConcurrentHashMap<>();

	volatile byte[] received;

	final AtomicInteger status = new AtomicInteger(201);

	WebPushSender sender;

	@BeforeEach
	void setUp() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/push", exchange -> {
			exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.getFirst()));
			received = exchange.getRequestBody().readAllBytes();
			exchange.sendResponseHeaders(status.get(), -1);
			exchange.close();
		});
		server.start();
		sender = new WebPushSender(new VapidKeys(PUBLIC, PRIVATE, "https://fridge.example.com"),
				JsonMapper.builder().build(), Clock.fixed(NOW, ZoneOffset.UTC), HttpClient.newHttpClient());
	}

	@AfterEach
	void tearDown() {
		server.stop(0);
	}

	@Test
	void sendsEncryptedMessageSignedWithVapid() throws Exception {
		KeyPair browser = WebPushCrypto.newKeyPair();
		byte[] browserPublic = WebPushCrypto.rawPublic((ECPublicKey) browser.getPublic());
		byte[] auth = new byte[16];
		new SecureRandom().nextBytes(auth);
		PushSubscription subscription = subscription(browserPublic, auth);

		PushSender.Result result = sender.send(subscription, new PushMessage("유통기한이 다가와요", "두부 오늘까지", "expiry", "/"));

		assertThat(result).isEqualTo(PushSender.Result.SENT);
		assertThat(headers).containsEntry("content-encoding", "aes128gcm")
			.containsEntry("ttl", "43200")
			.containsEntry("urgency", "normal");

		// Authorization: vapid t=<JWT>, k=<공개키>. aud는 구독 주소의 출처, 공개키로 서명 확인
		String authorization = headers.get("authorization");
		assertThat(authorization).startsWith("vapid t=").endsWith(", k=" + PUBLIC);
		SignedJWT jwt = SignedJWT.parse(authorization.substring("vapid t=".length(), authorization.indexOf(',')));
		assertThat(jwt.verify(new ECDSAVerifier(WebPushCrypto.publicKey(WebPushCrypto.decodeBase64Url(PUBLIC))))).isTrue();
		assertThat(jwt.getJWTClaimsSet().getAudience()).containsExactly("http://127.0.0.1:" + server.getAddress().getPort());
		assertThat(jwt.getJWTClaimsSet().getSubject()).isEqualTo("https://fridge.example.com");
		assertThat(jwt.getJWTClaimsSet().getExpirationTime().toInstant()).isEqualTo(NOW.plus(VapidKeys.TOKEN_TTL));

		// 브라우저 키로만 풀린다
		assertThat(WebPushCryptoTest.decrypt(received, browser, browserPublic, auth))
			.isEqualTo("{\"title\":\"유통기한이 다가와요\",\"body\":\"두부 오늘까지\",\"tag\":\"expiry\",\"url\":\"/\"}");
	}

	@Test
	void endedSubscriptionIsGoneOtherErrorsFail() {
		PushSubscription subscription = subscription(
				WebPushCrypto.rawPublic((ECPublicKey) WebPushCrypto.newKeyPair().getPublic()), new byte[16]);
		PushMessage message = new PushMessage("t", "b", "test", "/");

		status.set(410);
		assertThat(sender.send(subscription, message)).isEqualTo(PushSender.Result.GONE);
		status.set(404);
		assertThat(sender.send(subscription, message)).isEqualTo(PushSender.Result.GONE);
		status.set(429);
		assertThat(sender.send(subscription, message)).isEqualTo(PushSender.Result.FAILED);
		server.stop(0);
		assertThat(sender.send(subscription, message)).isEqualTo(PushSender.Result.FAILED);
	}

	@Test
	void mismatchedVapidKeysFailFast() {
		String otherPublic = WebPushCrypto
			.base64Url(WebPushCrypto.rawPublic((ECPublicKey) WebPushCrypto.newKeyPair().getPublic()));
		org.assertj.core.api.Assertions
			.assertThatThrownBy(() -> new VapidKeys(otherPublic, PRIVATE, "https://fridge.example.com"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("짝");
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> new VapidKeys(PUBLIC, PRIVATE, "fridge.example.com"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private PushSubscription subscription(byte[] p256dh, byte[] auth) {
		PushSubscription subscription = new PushSubscription(1L,
				"http://127.0.0.1:" + server.getAddress().getPort() + "/push/abc", WebPushCrypto.base64Url(p256dh),
				WebPushCrypto.base64Url(auth));
		ReflectionTestUtils.setField(subscription, "id", 1L);
		return subscription;
	}

}
