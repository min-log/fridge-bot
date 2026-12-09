package com.fridgebot.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.fridgebot.TestcontainersConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * 모든 통합 테스트가 같은 설정을 써서 Spring 컨텍스트와 컨테이너를 한 번만 띄우게 한다.
 * AI는 실제 API 대신 {@link StubChatModel}이, 임베딩은 {@link StubEmbeddingModel}이, 네이버 검색은 {@link StubNaverSearch}가 답하고, 푸시는 {@link RecordingPushSender}가 기록만 한다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, StubChatModel.Config.class, StubNaverSearch.Config.class,
		StubEmbeddingModel.Config.class, RecordingPushSender.Config.class })
public @interface IntegrationTest {

}
