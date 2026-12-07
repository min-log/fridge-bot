package com.fridgebot.notification;

import java.net.URI;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * VAPID(RFC 8292) 키 한 쌍. 푸시 서비스에 "이 앱 서버가 보낸 요청"임을 ES256 JWT로 증명한다.
 * 브라우저는 구독할 때 받은 공개키와 다른 키로 서명한 요청을 거절한다.
 */
public final class VapidKeys {

	/** 푸시 서비스가 받는 최대 유효 기간은 24시간 */
	static final Duration TOKEN_TTL = Duration.ofHours(12);

	private final byte[] rawPublic;

	private final ECPublicKey publicKey;

	private final ECPrivateKey privateKey;

	private final String subject;

	/** 형식이 틀리거나 두 키가 짝이 아니면 IllegalArgumentException (앱이 뜨지 않게 해 바로 알 수 있게) */
	public VapidKeys(String publicKeyBase64Url, String privateKeyBase64Url, String subject) {
		this.rawPublic = WebPushCrypto.decodeBase64Url(publicKeyBase64Url);
		this.publicKey = WebPushCrypto.publicKey(rawPublic);
		this.privateKey = WebPushCrypto.privateKey(WebPushCrypto.decodeBase64Url(privateKeyBase64Url));
		if (!subject.startsWith("https://") && !subject.startsWith("mailto:") && !subject.startsWith("http://localhost")) {
			throw new IllegalArgumentException("VAPID subject는 https: 또는 mailto: 주소여야 합니다");
		}
		this.subject = subject;
		SignedJWT probe = sign("https://example.com", Instant.now());
		try {
			if (!probe.verify(new ECDSAVerifier(publicKey))) {
				throw new IllegalArgumentException("VAPID 공개키와 비밀키가 짝이 아닙니다");
			}
		}
		catch (JOSEException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** 브라우저가 구독할 때 쓰는 공개키 (base64url) */
	public String publicKey() {
		return WebPushCrypto.base64Url(rawPublic);
	}

	/** Authorization 헤더 값: {@code vapid t=<JWT>, k=<공개키>}. aud는 구독 주소의 출처 */
	public String authorization(URI endpoint, Instant now) {
		String audience = endpoint.getScheme() + "://" + endpoint.getRawAuthority();
		return "vapid t=" + sign(audience, now).serialize() + ", k=" + publicKey();
	}

	private SignedJWT sign(String audience, Instant now) {
		JWTClaimsSet claims = new JWTClaimsSet.Builder().audience(audience)
			.expirationTime(Date.from(now.plus(TOKEN_TTL)))
			.subject(subject)
			.build();
		SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).type(JOSEObjectType.JWT).build(), claims);
		try {
			jwt.sign(new ECDSASigner(privateKey));
		}
		catch (JOSEException ex) {
			throw new IllegalStateException("VAPID 서명 실패", ex);
		}
		return jwt;
	}

}
