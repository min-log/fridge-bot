package com.fridgebot.menu;

import java.time.Clock;
import java.time.Duration;
import java.time.format.DateTimeFormatter;

import com.fridgebot.common.TimeConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 네이버 검색 API 하루 호출 수 (앱 전체, 한국 날짜 기준). 네이버 한도(하루 25,000회)를 넘기 전에 메뉴 찾기를 닫는다.
 * 한도는 Client ID 하나에 걸리므로 사용자별이 아니라 앱 전체로 센다
 */
@Component
public class NaverQuota {

	static final String PREFIX = "naver:quota:";

	private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

	private final StringRedisTemplate redis;

	private final Clock clock;

	private final int dailyLimit;

	public NaverQuota(StringRedisTemplate redis, Clock clock, @Value("${app.naver.daily-limit}") int dailyLimit) {
		this.redis = redis;
		this.clock = clock;
		this.dailyLimit = dailyLimit;
	}

	/** 오늘 쓴 횟수 */
	public long used() {
		String value = redis.opsForValue().get(key());
		return value == null ? 0 : Long.parseLong(value);
	}

	public int dailyLimit() {
		return dailyLimit;
	}

	/** 오늘 한도를 다 썼는가 */
	public boolean exhausted() {
		return used() >= dailyLimit;
	}

	/**
	 * 한 번 쓴다. 한도를 넘으면 쓰지 않고 예외
	 * @throws NaverSearch.UnavailableException NAVER_LIMIT
	 */
	public void acquire() {
		String key = key();
		Long count = redis.opsForValue().increment(key);
		if (count != null && count == 1) {
			redis.expire(key, Duration.ofDays(2));
		}
		if (count != null && count > dailyLimit) {
			throw new NaverSearch.UnavailableException("NAVER_LIMIT", "오늘 네이버 검색 한도에 도달함", null);
		}
	}

	/** 네이버가 한도 초과(429)라고 하면 오늘은 더 부르지 않는다 (다른 곳에서 같은 키를 썼을 수 있다) */
	public void exhaust() {
		String key = key();
		redis.opsForValue().set(key, String.valueOf(dailyLimit), Duration.ofDays(2));
	}

	private String key() {
		return PREFIX + TimeConfig.today(clock).format(DAY);
	}

}
