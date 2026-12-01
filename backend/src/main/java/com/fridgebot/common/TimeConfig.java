package com.fridgebot.common;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 만료 시각 계산을 테스트에서 고정할 수 있도록 Clock을 빈으로 둔다. */
@Configuration(proxyBeanMethods = false)
public class TimeConfig {

	/** 날짜(유통기한·구매일)는 사용자가 사는 한국 시간 기준으로 계산한다. 저장 시각은 UTC. */
	public static final ZoneId APP_ZONE = ZoneId.of("Asia/Seoul");

	public static LocalDate today(Clock clock) {
		return LocalDate.now(clock.withZone(APP_ZONE));
	}

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
