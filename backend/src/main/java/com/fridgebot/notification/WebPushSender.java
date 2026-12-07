package com.fridgebot.notification;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * 푸시 서비스(FCM·Mozilla·Apple·WNS)에 암호화한 알림을 보낸다 (RFC 8030, 8291, 8292).
 * 재시도는 하지 않는다: 다음 날 알림이 다시 오고, 실패는 notification_logs에 남는다.
 */
@Slf4j
public class WebPushSender implements PushSender {

	/** 기기가 꺼져 있으면 푸시 서비스가 이만큼 들고 있다가 전한다. 하루 지난 유통기한 알림은 의미가 없다 */
	static final Duration TTL = Duration.ofHours(12);

	private final VapidKeys vapidKeys;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	private final HttpClient http;

	public WebPushSender(VapidKeys vapidKeys, JsonMapper jsonMapper, Clock clock, HttpClient http) {
		this.vapidKeys = vapidKeys;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
		this.http = http;
	}

	@Override
	public Result send(PushSubscription subscription, PushMessage message) {
		URI endpoint = URI.create(subscription.getEndpoint());
		byte[] body = WebPushCrypto.encrypt(jsonMapper.writeValueAsString(message).getBytes(StandardCharsets.UTF_8),
				WebPushCrypto.decodeBase64Url(subscription.getP256dh()),
				WebPushCrypto.decodeBase64Url(subscription.getAuth()));
		HttpRequest request = HttpRequest.newBuilder(endpoint)
			.timeout(Duration.ofSeconds(10))
			.header("Authorization", vapidKeys.authorization(endpoint, clock.instant()))
			.header("TTL", String.valueOf(TTL.toSeconds()))
			.header("Urgency", "normal")
			.header("Content-Encoding", "aes128gcm")
			.header("Content-Type", "application/octet-stream")
			.POST(HttpRequest.BodyPublishers.ofByteArray(body))
			.build();
		try {
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			int status = response.statusCode();
			if (status >= 200 && status < 300) {
				return Result.SENT;
			}
			if (status == 404 || status == 410) {
				return Result.GONE;
			}
			log.warn("푸시 실패 subscription={} host={} status={} body={}", subscription.getId(), endpoint.getHost(),
					status, abbreviate(response.body()));
			return Result.FAILED;
		}
		catch (IOException ex) {
			log.warn("푸시 실패 subscription={} host={} {}", subscription.getId(), endpoint.getHost(), ex.toString());
			return Result.FAILED;
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return Result.FAILED;
		}
	}

	private static String abbreviate(String text) {
		return text == null || text.length() <= 200 ? text : text.substring(0, 200) + "…";
	}

}
