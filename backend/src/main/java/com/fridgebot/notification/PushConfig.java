package com.fridgebot.notification;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PushProperties.class)
public class PushConfig {

	@Bean
	VapidKeys vapidKeys(PushProperties properties) {
		return new VapidKeys(properties.vapidPublicKey(), properties.vapidPrivateKey(), properties.subject());
	}

	@Bean
	PushSender pushSender(VapidKeys vapidKeys, JsonMapper jsonMapper, Clock clock) {
		HttpClient http = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(5))
			.followRedirects(HttpClient.Redirect.NEVER)
			.build();
		return new WebPushSender(vapidKeys, jsonMapper, clock, http);
	}

}
