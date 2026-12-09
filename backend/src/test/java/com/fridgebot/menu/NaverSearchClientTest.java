package com.fridgebot.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.fridgebot.menu.NaverSearch.SearchResult;
import com.fridgebot.menu.NaverSearch.UnavailableException;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;

/** 네이버 대신 HTTP 서버가 /v1/search/blog.json 형식으로 답한다. 키는 테스트용 가짜 값 */
class NaverSearchClientTest {

	final AtomicReference<String> query = new AtomicReference<>();

	final AtomicReference<Headers> headers = new AtomicReference<>();

	volatile int status = 200;

	static final int LIMIT = 3;

	volatile long todayCount = 1;

	HttpServer server;

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/v1/search/blog.json", exchange -> {
			query.set(exchange.getRequestURI().getRawQuery());
			headers.set(exchange.getRequestHeaders());
			byte[] body = (status == 200 ? """
					{"total":2,"items":[
					 {"title":"<b>집들이</b> 음식 &quot;밀푀유나베&quot; &amp; 월남쌈","link":"https://blog.example/1",
					  "description":"손님 <b>상차림</b>에 좋아요","bloggername":"a"},
					 {"title":"링크 없는 글","link":"","description":""}]}"""
					: "{\"errorCode\":\"024\",\"errorMessage\":\"Authentication failed\"}")
				.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
	}

	@AfterEach
	void stopServer() {
		server.stop(0);
	}

	@Test
	void sendsKeysAndCleansTitles() {
		List<SearchResult> results = client("test-id", "test-secret").blog("집들이 음식", 15);

		assertThat(results).containsExactly(
				new SearchResult("집들이 음식 \"밀푀유나베\" & 월남쌈", "손님 상차림에 좋아요", "https://blog.example/1"));
		assertThat(query.get()).isEqualTo("query=%EC%A7%91%EB%93%A4%EC%9D%B4+%EC%9D%8C%EC%8B%9D&display=15&sort=sim");
		assertThat(headers.get().getFirst("X-Naver-Client-Id")).isEqualTo("test-id");
		assertThat(headers.get().getFirst("X-Naver-Client-Secret")).isEqualTo("test-secret");
	}

	@Test
	void failuresBecomeCodes() {
		assertThatThrownBy(() -> client("", "").blog("집들이", 10)).isInstanceOfSatisfying(UnavailableException.class,
				ex -> assertThat(ex.getCode()).isEqualTo("NAVER_NOT_CONFIGURED"));

		status = 401;
		assertThatThrownBy(() -> client("test-id", "wrong").blog("집들이", 10))
			.isInstanceOfSatisfying(UnavailableException.class, ex -> assertThat(ex.getCode()).isEqualTo("NAVER_ERROR"));

		status = 429;
		assertThatThrownBy(() -> client("test-id", "test-secret").blog("집들이", 10))
			.isInstanceOfSatisfying(UnavailableException.class, ex -> assertThat(ex.getCode()).isEqualTo("NAVER_LIMIT"));
		// 네이버가 한도라고 하면 오늘은 닫는다 (센 횟수를 한도로 채운다)
		verify(values).set(anyString(), eq(String.valueOf(LIMIT)), any(Duration.class));
	}

	@Test
	void stopsBeforeNaversDailyLimit() {
		todayCount = LIMIT + 1;

		assertThatThrownBy(() -> client("test-id", "test-secret").blog("집들이", 10))
			.isInstanceOfSatisfying(UnavailableException.class, ex -> assertThat(ex.getCode()).isEqualTo("NAVER_LIMIT"));
		assertThat(query.get()).as("네이버를 부르지 않는다").isNull();
	}

	@SuppressWarnings("unchecked")
	final ValueOperations<String, String> values = mock(ValueOperations.class);

	private NaverSearchClient client(String id, String secret) {
		StringRedisTemplate redis = mock(StringRedisTemplate.class);
		when(redis.opsForValue()).thenReturn(values);
		when(values.increment(anyString())).thenAnswer(invocation -> todayCount);
		MockEnvironment environment = new MockEnvironment().withProperty("NAVER_CLIENT_ID", id)
			.withProperty("NAVER_CLIENT_SECRET", secret);
		NaverQuota quota = new NaverQuota(redis, Clock.systemUTC(), LIMIT);
		return new NaverSearchClient(JsonMapper.builder().build(), quota, environment,
				"http://127.0.0.1:" + server.getAddress().getPort() + "/");
	}

}
