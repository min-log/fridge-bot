package com.fridgebot.notification;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Web Push 메시지 암호화(RFC 8291, aes128gcm)와 P-256 키 변환. JDK 암호 기능만 쓴다 (ADR 0021).
 * 브라우저는 구독할 때 받은 공개키(p256dh)·인증 비밀(auth)로만 내용을 풀 수 있고, 푸시 서비스는 내용을 볼 수 없다.
 */
public final class WebPushCrypto {

	/** 레코드 크기. 알림 내용은 한 레코드에 들어가야 한다 */
	static final int RECORD_SIZE = 4096;

	/** 한 레코드에 담을 수 있는 내용 최대 길이: 4096 - 헤더(86) - 태그(16) - 구분자(1) */
	public static final int MAX_PAYLOAD = RECORD_SIZE - 86 - 16 - 1;

	private static final ECParameterSpec P256 = p256();

	private static final SecureRandom RANDOM = new SecureRandom();

	private WebPushCrypto() {
	}

	/** 브라우저 공개키(p256dh)·인증 비밀(auth)로 내용을 암호화한 요청 본문 */
	public static byte[] encrypt(byte[] payload, byte[] uaPublic, byte[] authSecret) {
		byte[] salt = new byte[16];
		RANDOM.nextBytes(salt);
		return encrypt(payload, uaPublic, authSecret, newKeyPair(), salt);
	}

	/** 테스트에서 임시 키·salt를 정해 RFC 8291 부록 A 예시와 비교하려고 열어 둔다 */
	static byte[] encrypt(byte[] payload, byte[] uaPublic, byte[] authSecret, KeyPair asKeys, byte[] salt) {
		if (payload.length > MAX_PAYLOAD) {
			throw new IllegalArgumentException("알림 내용이 너무 깁니다: " + payload.length + "바이트");
		}
		try {
			byte[] asPublic = rawPublic((ECPublicKey) asKeys.getPublic());
			KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
			agreement.init(asKeys.getPrivate());
			agreement.doPhase(publicKey(uaPublic), true);
			byte[] ecdhSecret = agreement.generateSecret();

			// IKM = HKDF(auth, ecdh, "WebPush: info" || 0 || ua_public || as_public, 32)
			byte[] prkKey = hmac(authSecret, ecdhSecret);
			byte[] keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), uaPublic, asPublic,
					new byte[] { 1 });
			byte[] ikm = hmac(prkKey, keyInfo);

			byte[] prk = hmac(salt, ikm);
			byte[] cek = Arrays.copyOf(hmac(prk, "Content-Encoding: aes128gcm\0\1".getBytes(StandardCharsets.US_ASCII)),
					16);
			byte[] nonce = Arrays.copyOf(hmac(prk, "Content-Encoding: nonce\0\1".getBytes(StandardCharsets.US_ASCII)), 12);

			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
			// 마지막 레코드 구분자 0x02, 덧붙임 없음
			byte[] ciphertext = cipher.doFinal(concat(payload, new byte[] { 2 }));

			return ByteBuffer.allocate(16 + 4 + 1 + asPublic.length + ciphertext.length)
				.put(salt)
				.putInt(RECORD_SIZE)
				.put((byte) asPublic.length)
				.put(asPublic)
				.put(ciphertext)
				.array();
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Web Push 암호화 실패", ex);
		}
	}

	public static KeyPair newKeyPair() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
			generator.initialize(new ECGenParameterSpec("secp256r1"));
			return generator.generateKeyPair();
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** 비압축 형식 공개키(0x04 || X || Y, 65바이트) → 키 객체. 형식이 틀리면 IllegalArgumentException */
	public static ECPublicKey publicKey(byte[] raw) {
		if (raw.length != 65 || raw[0] != 4) {
			throw new IllegalArgumentException("P-256 비압축 공개키가 아닙니다");
		}
		ECPoint point = new ECPoint(new BigInteger(1, Arrays.copyOfRange(raw, 1, 33)),
				new BigInteger(1, Arrays.copyOfRange(raw, 33, 65)));
		// JDK는 곡선 위의 점인지 확인하지 않는다. 곡선 밖의 점으로 ECDH를 하면 비밀 정보가 샐 수 있다
		if (!onCurve(point)) {
			throw new IllegalArgumentException("P-256 곡선 위의 점이 아닙니다");
		}
		try {
			return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(point, P256));
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalArgumentException("P-256 공개키가 아닙니다", ex);
		}
	}

	/** 32바이트 비밀키 값(d) → 키 객체 */
	public static ECPrivateKey privateKey(byte[] raw) {
		if (raw.length != 32) {
			throw new IllegalArgumentException("P-256 비밀키는 32바이트입니다");
		}
		try {
			return (ECPrivateKey) KeyFactory.getInstance("EC")
				.generatePrivate(new ECPrivateKeySpec(new BigInteger(1, raw), P256));
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalArgumentException("P-256 비밀키가 아닙니다", ex);
		}
	}

	public static byte[] rawPublic(ECPublicKey key) {
		return concat(new byte[] { 4 }, fixed32(key.getW().getAffineX()), fixed32(key.getW().getAffineY()));
	}

	public static byte[] rawPrivate(ECPrivateKey key) {
		return fixed32(key.getS());
	}

	public static byte[] decodeBase64Url(String value) {
		return Base64.getUrlDecoder().decode(value.strip().replace("=", ""));
	}

	public static String base64Url(byte[] value) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
	}

	private static byte[] fixed32(BigInteger value) {
		byte[] bytes = value.toByteArray();
		if (bytes.length == 32) {
			return bytes;
		}
		byte[] out = new byte[32];
		int copy = Math.min(bytes.length, 32);
		System.arraycopy(bytes, bytes.length - copy, out, 32 - copy, copy);
		return out;
	}

	private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(key, "HmacSHA256"));
		return mac.doFinal(data);
	}

	private static byte[] concat(byte[]... parts) {
		int length = 0;
		for (byte[] part : parts) {
			length += part.length;
		}
		ByteBuffer buffer = ByteBuffer.allocate(length);
		for (byte[] part : parts) {
			buffer.put(part);
		}
		return buffer.array();
	}

	/** y² = x³ + ax + b (mod p) */
	private static boolean onCurve(ECPoint point) {
		BigInteger p = ((ECFieldFp) P256.getCurve().getField()).getP();
		BigInteger x = point.getAffineX();
		BigInteger y = point.getAffineY();
		if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0) {
			return false;
		}
		BigInteger right = x.pow(3).add(P256.getCurve().getA().multiply(x)).add(P256.getCurve().getB()).mod(p);
		return y.modPow(BigInteger.TWO, p).equals(right);
	}

	private static ECParameterSpec p256() {
		try {
			AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
			parameters.init(new ECGenParameterSpec("secp256r1"));
			return parameters.getParameterSpec(ECParameterSpec.class);
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
