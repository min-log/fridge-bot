package com.fridgebot.notification;

import java.util.List;

import com.fridgebot.common.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 푸시 구독 등록·해제와 한 사람의 모든 기기로 보내기 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushService {

	private final PushSubscriptionRepository subscriptions;

	private final PushSender sender;

	/**
	 * 같은 주소(브라우저)가 이미 있으면 키를 새로 하고 지금 사용자로 옮긴다.
	 * 한 브라우저에서 계정을 바꿔 로그인하면 알림도 새 계정 것만 온다.
	 */
	@Transactional
	public void subscribe(Long userId, String endpoint, String p256dh, String auth) {
		validate(endpoint, p256dh, auth);
		subscriptions.findByEndpoint(endpoint)
			.ifPresentOrElse(existing -> existing.renew(userId, p256dh, auth),
					() -> subscriptions.save(new PushSubscription(userId, endpoint, p256dh, auth)));
	}

	/** 내 구독만 지운다. 없으면 아무 일도 하지 않는다 (다시 눌러도 같은 결과) */
	@Transactional
	public void unsubscribe(Long userId, String endpoint) {
		subscriptions.deleteByEndpointAndUserId(endpoint, userId);
	}

	/** 내 기기로 시험 알림. 받은 기기 수를 돌려준다 */
	public int sendTest(Long userId) {
		if (subscriptions.findByUserId(userId).isEmpty()) {
			throw ApiException.notFound("PUSH_NOT_SUBSCRIBED", "알림을 켠 기기가 없습니다.");
		}
		return sendToUser(userId, new PushMessage("알림이 잘 와요", "유통기한이 다가오면 아침 9시에 알려 드릴게요.", "test", "/"));
	}

	/**
	 * 사용자의 모든 기기로 보낸다. 받은 기기 수를 돌려준다. 끝난 구독(404·410)은 지운다.
	 * 외부 요청 동안 DB 트랜잭션을 열어 두지 않는다.
	 */
	public int sendToUser(Long userId, PushMessage message) {
		List<PushSubscription> targets = subscriptions.findByUserId(userId);
		int sent = 0;
		for (PushSubscription subscription : targets) {
			PushSender.Result result = sender.send(subscription, message);
			if (result == PushSender.Result.SENT) {
				sent++;
			}
			else if (result == PushSender.Result.GONE) {
				log.info("끝난 푸시 구독 삭제 subscription={} user={}", subscription.getId(), userId);
				subscriptions.deleteById(subscription.getId());
			}
		}
		return sent;
	}

	private static void validate(String endpoint, String p256dh, String auth) {
		if (!PushEndpoint.isAllowed(endpoint)) {
			throw invalid("지원하지 않는 푸시 주소입니다.");
		}
		try {
			WebPushCrypto.publicKey(WebPushCrypto.decodeBase64Url(p256dh));
			if (WebPushCrypto.decodeBase64Url(auth).length != 16) {
				throw invalid("auth 값이 올바르지 않습니다.");
			}
		}
		catch (IllegalArgumentException ex) {
			throw invalid("구독 키가 올바르지 않습니다.");
		}
	}

	private static ApiException invalid(String detail) {
		return ApiException.badRequest("INVALID_PUSH_SUBSCRIPTION", detail);
	}

}
