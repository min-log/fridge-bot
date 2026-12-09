package com.fridgebot.recipe;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 식품의약품안전처 "조리식품의 레시피 DB" Open API (식품안전나라 COOKRCP01).
 * 주소: {baseUrl}/{인증키}/COOKRCP01/json/{시작}/{끝}. 인증키가 주소에 들어가므로 로그에 주소를 남기지 않는다.
 */
public class PublicRecipeClient {

	static final String SERVICE = "COOKRCP01";

	/** 조리 단계 칸 MANUAL01 ~ MANUAL20 */
	static final int MAX_STEPS = 20;

	/** 단계 앞 번호("1. ")와, 원본 문장 끝에 붙어 있는 영문 한 글자("…건진다.a") */
	private static final Pattern STEP_NUMBER = Pattern.compile("^\\s*\\d+\\s*[.)]\\s*");

	private static final Pattern STEP_TRAILING_LETTER = Pattern.compile("(?<=[.!?)\\]가-힣])\\s*[a-z]\\s*$");

	private final HttpClient http;

	private final JsonMapper jsonMapper;

	private final String baseUrl;

	private final String apiKey;

	public PublicRecipeClient(HttpClient http, JsonMapper jsonMapper, String baseUrl, String apiKey) {
		this.http = http;
		this.jsonMapper = jsonMapper;
		this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
		this.apiKey = apiKey;
	}

	/** 원본 레시피 한 건 */
	public record Row(String externalId, String title, String category, String ingredients, List<String> steps) {
	}

	/** 한 쪽 결과와 전체 건수 */
	public record Page(int totalCount, List<Row> rows) {
	}

	/** start~end (1부터, 끝 포함) */
	public Page fetch(int start, int end) {
		URI uri = URI.create("%s/%s/%s/json/%d/%d".formatted(baseUrl, URLEncoder.encode(apiKey, StandardCharsets.UTF_8),
				SERVICE, start, end));
		HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60)).GET().build();
		HttpResponse<String> response;
		try {
			response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		}
		catch (IOException ex) {
			throw new IllegalStateException("레시피 API 요청 실패 (" + start + "~" + end + "): " + ex.getMessage(), ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("레시피 API 요청이 중단됨", ex);
		}
		if (response.statusCode() != 200) {
			throw new IllegalStateException("레시피 API 응답 " + response.statusCode() + " (" + start + "~" + end + ")");
		}
		return parse(jsonMapper.readTree(response.body()));
	}

	Page parse(JsonNode root) {
		JsonNode service = root.path(SERVICE);
		JsonNode result = service.isMissingNode() ? root.path("RESULT") : service.path("RESULT");
		String code = result.path("CODE").asString("");
		// INFO-000 정상, INFO-200 해당하는 데이터 없음
		if (code.equals("INFO-200")) {
			return new Page(0, List.of());
		}
		if (!code.equals("INFO-000")) {
			throw new IllegalStateException("레시피 API 오류 " + code + ": " + result.path("MSG").asString(""));
		}
		List<Row> rows = new ArrayList<>();
		for (JsonNode row : service.path("row")) {
			rows.add(new Row(text(row, "RCP_SEQ"), text(row, "RCP_NM"), blankToNull(text(row, "RCP_PAT2")),
					text(row, "RCP_PARTS_DTLS"), steps(row)));
		}
		return new Page(Integer.parseInt(service.path("total_count").asString("0").strip()), rows);
	}

	static List<String> steps(JsonNode row) {
		List<String> steps = new ArrayList<>();
		for (int i = 1; i <= MAX_STEPS; i++) {
			String step = cleanStep(text(row, "MANUAL%02d".formatted(i)));
			if (!step.isEmpty()) {
				steps.add(step);
			}
		}
		return steps;
	}

	static String cleanStep(String step) {
		String clean = step.replaceAll("\\s+", " ").strip();
		clean = STEP_NUMBER.matcher(clean).replaceFirst("");
		return STEP_TRAILING_LETTER.matcher(clean).replaceFirst("").strip();
	}

	private static String text(JsonNode row, String field) {
		return row.path(field).asString("").strip();
	}

	private static String blankToNull(String value) {
		return value.isEmpty() ? null : value;
	}

}
