package com.fridgebot.menu;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.fridgebot.common.TimeConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 네이버 검색 API (https://openapi.naver.com/v1/search/blog.json).
 * 키(NAVER_CLIENT_ID, NAVER_CLIENT_SECRET)가 없으면 앱은 뜨고 메뉴 찾기만 안 된다.
 * 하루 호출 수를 Redis로 세어 네이버 한도(25,000회)보다 먼저 멈춘다.
 */
@Slf4j
@Component
public class NaverSearchClient implements NaverSearch {

	static final String QUOTA_PREFIX = "naver:quota:";

	/** 네이버 검색 API 하루 한도 25,000회보다 조금 적게 */
	static final int DAILY_LIMIT = 24_000;

	private static final Pattern TAG = Pattern.compile("<[^>]+>");

	private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

	private final JsonMapper jsonMapper;

	private final StringRedisTemplate redis;

	private final Clock clock;

	private final String baseUrl;

	private final String clientId;

	private final String clientSecret;

	public NaverSearchClient(JsonMapper jsonMapper, StringRedisTemplate redis, Clock clock, Environment environment,
			@Value("${app.naver.base-url}") String baseUrl) {
		this.jsonMapper = jsonMapper;
		this.redis = redis;
		this.clock = clock;
		this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
		this.clientId = environment.getProperty("NAVER_CLIENT_ID", "").strip();
		this.clientSecret = environment.getProperty("NAVER_CLIENT_SECRET", "").strip();
	}

	@Override
	public List<SearchResult> blog(String query, int display) {
		if (clientId.isEmpty() || clientSecret.isEmpty()) {
			throw new UnavailableException("NAVER_NOT_CONFIGURED", "NAVER_CLIENT_ID·NAVER_CLIENT_SECRET이 없음", null);
		}
		countToday();
		URI uri = URI.create("%s/v1/search/blog.json?query=%s&display=%d&sort=sim".formatted(baseUrl,
				URLEncoder.encode(query, StandardCharsets.UTF_8), Math.clamp(display, 1, 100)));
		HttpRequest request = HttpRequest.newBuilder(uri)
			.timeout(Duration.ofSeconds(10))
			.header("X-Naver-Client-Id", clientId)
			.header("X-Naver-Client-Secret", clientSecret)
			.GET()
			.build();
		HttpResponse<String> response;
		try {
			response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		}
		catch (IOException ex) {
			throw new UnavailableException("NAVER_ERROR", "네이버 검색 요청 실패: " + ex.getMessage(), ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new UnavailableException("NAVER_ERROR", "네이버 검색 요청이 중단됨", ex);
		}
		if (response.statusCode() == 429) {
			throw new UnavailableException("NAVER_LIMIT", "네이버 검색 한도 초과", null);
		}
		if (response.statusCode() != 200) {
			// 본문에 키가 들어가지 않으므로 상태와 오류 코드만 남긴다
			log.warn("네이버 검색 응답 {}: {}", response.statusCode(), errorCode(response.body()));
			throw new UnavailableException("NAVER_ERROR", "네이버 검색 응답 " + response.statusCode(), null);
		}
		return parse(response.body());
	}

	List<SearchResult> parse(String body) {
		JsonNode root;
		try {
			root = jsonMapper.readTree(body);
		}
		catch (JacksonException ex) {
			throw new UnavailableException("NAVER_ERROR", "네이버 검색 응답을 읽지 못함", ex);
		}
		List<SearchResult> results = new ArrayList<>();
		for (JsonNode item : root.path("items")) {
			String title = clean(item.path("title").asString(""));
			String link = item.path("link").asString("");
			if (!title.isEmpty() && link.startsWith("http")) {
				results.add(new SearchResult(title, clean(item.path("description").asString("")), link));
			}
		}
		return results;
	}

	/** 검색어 강조(&lt;b&gt;)와 HTML 문자 참조를 걷어 낸다 */
	static String clean(String text) {
		return TAG.matcher(text)
			.replaceAll("")
			.replace("&quot;", "\"")
			.replace("&#39;", "'")
			.replace("&apos;", "'")
			.replace("&lt;", "<")
			.replace("&gt;", ">")
			.replace("&nbsp;", " ")
			.replace("&amp;", "&")
			.replaceAll("\\s+", " ")
			.strip();
	}

	private void countToday() {
		String key = QUOTA_PREFIX + TimeConfig.today(clock).format(DAY);
		Long count = redis.opsForValue().increment(key);
		if (count != null && count == 1) {
			redis.expire(key, Duration.ofDays(2));
		}
		if (count != null && count > DAILY_LIMIT) {
			throw new UnavailableException("NAVER_LIMIT", "오늘 네이버 검색 한도에 도달함", null);
		}
	}

	private String errorCode(String body) {
		try {
			return jsonMapper.readTree(body).path("errorCode").asString("");
		}
		catch (JacksonException ex) {
			return "";
		}
	}

}
