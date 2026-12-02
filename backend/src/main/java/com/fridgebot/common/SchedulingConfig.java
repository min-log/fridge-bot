package com.fridgebot.common;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 정기 작업(영수증 이미지 정리, 이후 유통기한 알림 등)을 켠다. 시각은 한국 시간 기준으로 적는다. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class SchedulingConfig {

}
