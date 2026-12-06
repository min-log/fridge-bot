package com.fridgebot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

class WebPushCryptoTest {

	// RFC 8291 부록 A의 공개 예시 값 (실제 키 아님)
	static final String PLAINTEXT = "When I grow up, I want to be a watermelon";

	static final String AS_PRIVATE = "yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw";

	static final String AS_PUBLIC = "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8";

	static final String UA_PRIVATE = "q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94";

	static final String UA_PUBLIC = "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4";

	static final String AUTH_SECRET = "BTBZMqHH6r4Tts7J_aSIgg"; // gitleaks:allow (RFC 8291 공개 예시 값)

	static final String SALT = "DGv6ra1nlYgDCS1FRnbzlw";

	static final String EXPECTED = "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN";

	@Test
	void matchesRfc8291Example() {
		KeyPair asKeys = new KeyPair(WebPushCrypto.publicKey(b64(AS_PUBLIC)), WebPushCrypto.privateKey(b64(AS_PRIVATE)));

		byte[] body = WebPushCrypto.encrypt(PLAINTEXT.getBytes(StandardCharsets.UTF_8), b64(UA_PUBLIC), b64(AUTH_SECRET),
				asKeys, b64(SALT));

		assertThat(WebPushCrypto.base64Url(body)).isEqualTo(EXPECTED);
	}

	@Test
	void browserCanDecryptWithItsKeys() throws Exception {
		KeyPair ua = WebPushCrypto.newKeyPair();
		byte[] uaPublic = WebPushCrypto.rawPublic((java.security.interfaces.ECPublicKey) ua.getPublic());
		byte[] auth = new byte[16];
		new java.security.SecureRandom().nextBytes(auth);
		String message = "{\"title\":\"두부 오늘까지\"}";

		byte[] body = WebPushCrypto.encrypt(message.getBytes(StandardCharsets.UTF_8), uaPublic, auth);

		assertThat(decrypt(body, ua, uaPublic, auth)).isEqualTo(message);
	}

	@Test
	void keyRoundTripAndValidation() {
		KeyPair pair = WebPushCrypto.newKeyPair();
		byte[] rawPublic = WebPushCrypto.rawPublic((java.security.interfaces.ECPublicKey) pair.getPublic());
		byte[] rawPrivate = WebPushCrypto.rawPrivate((java.security.interfaces.ECPrivateKey) pair.getPrivate());

		assertThat(rawPublic).hasSize(65);
		assertThat(WebPushCrypto.rawPublic(WebPushCrypto.publicKey(rawPublic))).isEqualTo(rawPublic);
		assertThat(WebPushCrypto.rawPrivate(WebPushCrypto.privateKey(rawPrivate))).isEqualTo(rawPrivate);

		byte[] notOnCurve = rawPublic.clone();
		notOnCurve[64] ^= 1;
		assertThatThrownBy(() -> WebPushCrypto.publicKey(notOnCurve)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> WebPushCrypto.publicKey(new byte[33])).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> WebPushCrypto.encrypt(new byte[WebPushCrypto.MAX_PAYLOAD + 1], rawPublic, new byte[16]))
			.isInstanceOf(IllegalArgumentException.class);
	}

	/** 브라우저 쪽 복호화 (RFC 8291 3.4, RFC 8188) */
	static String decrypt(byte[] body, KeyPair ua, byte[] uaPublic, byte[] auth) throws Exception {
		byte[] salt = Arrays.copyOfRange(body, 0, 16);
		int idLength = body[20];
		byte[] asPublic = Arrays.copyOfRange(body, 21, 21 + idLength);
		byte[] ciphertext = Arrays.copyOfRange(body, 21 + idLength, body.length);

		KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
		agreement.init(ua.getPrivate());
		agreement.doPhase(WebPushCrypto.publicKey(asPublic), true);
		byte[] ecdh = agreement.generateSecret();

		byte[] info = new byte[14 + 65 + 65 + 1];
		System.arraycopy("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), 0, info, 0, 14);
		System.arraycopy(uaPublic, 0, info, 14, 65);
		System.arraycopy(asPublic, 0, info, 79, 65);
		info[144] = 1;
		byte[] ikm = hmac(hmac(auth, ecdh), info);
		byte[] prk = hmac(salt, ikm);
		byte[] cek = Arrays.copyOf(hmac(prk, "Content-Encoding: aes128gcm\0\1".getBytes(StandardCharsets.US_ASCII)), 16);
		byte[] nonce = Arrays.copyOf(hmac(prk, "Content-Encoding: nonce\0\1".getBytes(StandardCharsets.US_ASCII)), 12);

		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
		byte[] padded = cipher.doFinal(ciphertext);
		assertThat(padded[padded.length - 1]).isEqualTo((byte) 2);
		return new String(padded, 0, padded.length - 1, StandardCharsets.UTF_8);
	}

	static byte[] hmac(byte[] key, byte[] data) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(key, "HmacSHA256"));
		return mac.doFinal(data);
	}

	static byte[] b64(String value) {
		return WebPushCrypto.decodeBase64Url(value);
	}

}
