package com.fridgebot.notification;

import java.util.Optional;

/**
 * 유통기한 알림 단계. 같은 재료·같은 사람에게 단계마다 한 번만 보낸다.
 * 3일 남은 날을 놓쳐도(그날 등록했거나 서버가 멈춘 경우) 2일 남았을 때 D3 단계로 한 번 보낸다.
 */
public enum ExpiryStage {

	D3, D1, D0;

	/** 남은 날수의 단계. 3일보다 많이 남았거나 이미 지났으면 알림이 없다 */
	public static Optional<ExpiryStage> of(long daysLeft) {
		if (daysLeft == 0) {
			return Optional.of(D0);
		}
		if (daysLeft == 1) {
			return Optional.of(D1);
		}
		if (daysLeft == 2 || daysLeft == 3) {
			return Optional.of(D3);
		}
		return Optional.empty();
	}

}
