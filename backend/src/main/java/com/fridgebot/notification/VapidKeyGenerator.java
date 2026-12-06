package com.fridgebot.notification;

import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;

/**
 * 서버 .env에 넣을 VAPID 키 한 쌍을 만든다: {@code ./gradlew vapidKeys}.
 * 한 번 만든 키를 바꾸면 기존 구독이 모두 무효가 되어 사용자가 알림을 다시 켜야 한다.
 */
public final class VapidKeyGenerator {

	private VapidKeyGenerator() {
	}

	public static void main(String[] args) {
		KeyPair pair = WebPushCrypto.newKeyPair();
		System.out.println("VAPID_PUBLIC_KEY=" + WebPushCrypto.base64Url(WebPushCrypto.rawPublic((ECPublicKey) pair.getPublic())));
		System.out.println("VAPID_PRIVATE_KEY=" + WebPushCrypto.base64Url(WebPushCrypto.rawPrivate((ECPrivateKey) pair.getPrivate())));
	}

}
