package com.fridgebot.notification;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param vapidPublicKey VAPID 공개키 (VAPID_PUBLIC_KEY, base64url 65바이트). 브라우저가 구독할 때 쓴다
 * @param vapidPrivateKey VAPID 비밀키 (VAPID_PRIVATE_KEY, base64url 32바이트). 푸시 서비스에 보내는 요청에 서명한다
 * @param subject 푸시 서비스가 문제가 생기면 연락할 주소 (https: 또는 mailto:). 서비스 주소를 쓴다
 */
@Validated
@ConfigurationProperties("app.push")
public record PushProperties(@NotBlank String vapidPublicKey, @NotBlank String vapidPrivateKey,
		@NotBlank String subject) {
}
