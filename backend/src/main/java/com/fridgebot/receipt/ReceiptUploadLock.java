package com.fridgebot.receipt;

import java.time.Duration;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 같은 이미지를 동시에 두 번 올릴 때(더블 탭, 재전송) 한쪽만 통과시킨다 (SETNX, 10분).
 * 이미 저장된 중복은 DB 유니크 제약 (household_id, image_sha256)이 막는다.
 */
@Component
@RequiredArgsConstructor
public class ReceiptUploadLock {

	private static final String PREFIX = "receipt:lock:";

	private static final Duration TTL = Duration.ofMinutes(10);

	private final StringRedisTemplate redis;

	public boolean tryLock(Long householdId, String sha256) {
		return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key(householdId, sha256), "1", TTL));
	}

	public void unlock(Long householdId, String sha256) {
		redis.delete(key(householdId, sha256));
	}

	private static String key(Long householdId, String sha256) {
		return PREFIX + householdId + ":" + sha256;
	}

}
