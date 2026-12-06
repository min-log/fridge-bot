package com.fridgebot.notification;

/** 구독 하나에 알림을 보낸다. 테스트에서는 실제 푸시 서비스 대신 기록만 하는 구현으로 바꾼다 */
public interface PushSender {

	Result send(PushSubscription subscription, PushMessage message);

	enum Result {

		SENT,
		/** 구독이 끝났다 (404·410). 지운다 */
		GONE,
		/** 그 밖의 실패. 구독은 남긴다 */
		FAILED

	}

}
