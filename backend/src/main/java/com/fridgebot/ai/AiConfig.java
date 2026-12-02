package com.fridgebot.ai;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration(proxyBeanMethods = false)
@EnableAsync
@EnableConfigurationProperties(AiProperties.class)
public class AiConfig {

	public static final String EXECUTOR = "aiTaskExecutor";

	/**
	 * 요청 스레드를 막지 않도록 AI 호출(영수증 인식 등)을 따로 돌린다.
	 * 동시에 너무 많이 부르지 않게 스레드를 적게 두고, 종료할 때는 진행 중인 인식을 끝낸다.
	 */
	@Bean(EXECUTOR)
	ThreadPoolTaskExecutor aiTaskExecutor() {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix("ai-");
		executor.setCorePoolSize(2);
		executor.setMaxPoolSize(2);
		executor.setQueueCapacity(100);
		executor.setWaitForTasksToCompleteOnShutdown(true);
		executor.setAwaitTerminationSeconds(60);
		return executor;
	}

}
