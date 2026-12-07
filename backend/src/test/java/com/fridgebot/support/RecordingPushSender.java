package com.fridgebot.support;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.fridgebot.notification.PushMessage;
import com.fridgebot.notification.PushSender;
import com.fridgebot.notification.PushSubscription;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 통합 테스트용 PushSender. 실제 푸시 서비스로 보내지 않고 기록한다. 주소별로 결과를 정할 수 있다 */
public class RecordingPushSender implements PushSender {

	public record Sent(Long userId, String endpoint, PushMessage message) {
	}

	private final List<Sent> sent = new CopyOnWriteArrayList<>();

	private final Map<String, Result> results = new ConcurrentHashMap<>();

	@Override
	public Result send(PushSubscription subscription, PushMessage message) {
		Result result = results.getOrDefault(subscription.getEndpoint(), Result.SENT);
		if (result == Result.SENT) {
			sent.add(new Sent(subscription.getUserId(), subscription.getEndpoint(), message));
		}
		return result;
	}

	/** 이 주소로 보내면 이 결과를 돌려준다 */
	public void answer(String endpoint, Result result) {
		results.put(endpoint, result);
	}

	public List<Sent> sentTo(Long userId) {
		return sent.stream().filter(s -> s.userId().equals(userId)).toList();
	}

	@TestConfiguration(proxyBeanMethods = false)
	public static class Config {

		@Bean
		@Primary
		RecordingPushSender recordingPushSender() {
			return new RecordingPushSender();
		}

	}

}
