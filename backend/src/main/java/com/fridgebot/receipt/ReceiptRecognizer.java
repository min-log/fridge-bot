package com.fridgebot.receipt;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fridgebot.ai.AiCallException;
import com.fridgebot.ai.AiFeature;
import com.fridgebot.ai.AiGateway;
import com.fridgebot.ai.AiProperties;
import com.fridgebot.ai.AiProvider;
import com.fridgebot.ai.AiRequest;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 영수증 이미지를 AI(Claude 또는 로컬 Ollama, ADR 0023)에 보내 구조화 출력(JSON 스키마)으로 품목을 받는다.
 * 호출 제한·재시도·사용량 기록은 {@link AiGateway}가 맡는다.
 */
@Slf4j
@Component
public class ReceiptRecognizer {

	/** 생각(thinking) 토큰도 여기에 포함된다. 영수증 한 장의 출력은 보통 수천 토큰 이내 */
	static final int MAX_TOKENS = 16_000;

	private static final String INTRO = """
			한국 마트·편의점·시장 영수증 사진에서 구매 정보를 뽑는다. 결과는 냉장고 재고 앱에 들어간다.

			품목마다:
			- rawName: 영수증에 적힌 품목명 그대로
			- name: 재고 목록에 쓸 짧고 일반적인 이름. 브랜드·용량·행사 문구는 뺀다 (예: "매일 바이오 요거트 4입" → "요거트", "CJ 햇반 210g*3" → "햇반", "한우 등심 300g" → "소고기 등심")
			""";

	/**
	 * 분류·식품 여부. 분류 값은 영어 이름이라 뜻과 예시를 붙인다 (ADR 0023).
	 * 예시 품목은 확인용 가짜 영수증의 품목(마늘·대파·애호박·만두 등)을 피해 골라, 그 영수증으로 잰 결과가 부풀지 않게 한다.
	 * 분류 이름 자체(두부, 달걀)와 대표적인 비식품(봉투)은 겹친다.
	 */
	private static final String JUDGEMENT = """
			- food: 먹거나 마시는 것이면 true. 채소·과일·고기·생선·두부·달걀·유제품·냉동식품·과자·라면·양념·음료는 모두 true.
			  봉투·종량제봉투·세제·휴지·건전지·주방용품처럼 먹지 않는 것만 false. 애매하면 true
			- category: 아래 값 중 가장 가까운 것. food=true인데 ETC로 두는 일은 드물다
			  VEGETABLE 채소 (감자, 버섯, 상추, 시금치, 당근, 배추, 오이, 고추)
			  FRUIT 과일 (사과, 바나나, 딸기)
			  MEAT 고기 (소고기, 닭고기, 삼겹살, 목살, 다짐육)
			  SEAFOOD 수산물 (고등어, 새우, 오징어, 조개, 김, 미역)
			  EGG 달걀·계란, 메추리알
			  DAIRY 우유·유제품 (요거트, 치즈, 버터, 생크림)
			  TOFU_BEAN 두부·콩 제품 (순두부, 유부, 콩나물, 두유)
			  PROCESSED 가공식품 (햄, 소시지, 어묵, 베이컨, 통조림, 라면, 과자, 빵)
			  SIDE_DISH 반찬·조리된 음식 (김치, 나물, 젓갈, 도시락, 샐러드)
			  SAUCE 양념·소스·조미료 (간장, 고추장, 식용유, 설탕, 소금, 케첩)
			  GRAIN 쌀·곡물·면 (쌀, 잡곡, 밀가루, 국수, 떡, 햇반)
			  BEVERAGE 음료·물·주류 (생수, 주스, 커피, 탄산음료, 맥주)
			  FROZEN_FOOD 냉동식품 (냉동돈가스, 냉동피자, 아이스크림, 냉동볶음밥)
			  ETC 그 밖의 것과 먹지 않는 것 (food=false인 품목은 ETC)
			""";

	private static final String AMOUNTS = """
			- quantity·unit: 재고에 넣을 양
			  고기·생선·채소를 무게로 샀으면 그 무게 (예: "감자 2kg" 1개 → 2, KG / "삼겹살 600g" → 600, G)
			  포장된 제품은 산 개수 (예: "요거트 4입" 1개 → 4, PIECE / "생수 2L" 3개 → 3, PIECE / "냉동피자 1kg" 1개 → 1, PIECE)
			  단위는 PIECE 개, G 그램, KG 킬로그램, ML 밀리리터, L 리터, BAG 봉지, PACK 팩, BUNCH 묶음·단. 모르면 1, PIECE
			- amount: 그 줄의 금액 칸에 적힌 최종 금액(원) 그대로. 수량을 곱하지 않는다. 할인·쿠폰 줄은 따로 만들지 말고 해당 품목 amount에서 뺀다
			""";

	private static final String UNIT_PRICE = """
			- unitPrice: 영수증에 단가가 있으면 그 값, 없으면 null
			""";

	private static final String RECEIPT = """

			영수증 전체:
			- storeName: 가게 이름, purchasedOn: 구매일(YYYY-MM-DD, 보통 위쪽의 날짜·시각 줄), totalAmount: 최종 결제 금액. 읽을 수 없으면 null
			- 영수증이 아니거나 품목을 읽을 수 없으면 items를 빈 배열로 둔다. 보이지 않는 값을 지어내지 않는다
			""";

	/** Claude: 분류·식품 여부·단가까지 모델이 정한다 */
	static final String SYSTEM_PROMPT = INTRO + JUDGEMENT + AMOUNTS + UNIT_PRICE + RECEIPT;

	/**
	 * 로컬 모델: 읽기만 시키고 분류·식품 여부는 재료 목록 규칙으로 정한다 (ADR 0024).
	 * 작은 모델은 이 판단을 자주 틀렸고, 품목마다 세 칸을 덜 써서 답이 짧아진다 (답 쓰기가 가장 느리다)
	 */
	static final String COMPACT_PROMPT = INTRO + AMOUNTS + RECEIPT;

	/** 로컬 모델에게 묻지 않는 칸 */
	static final List<String> JUDGEMENT_FIELDS = List.of("category", "food", "unitPrice");

	private final AiGateway gateway;

	private final AiProperties properties;

	private final JsonMapper jsonMapper;

	public ReceiptRecognizer(AiGateway gateway, AiProperties properties, JsonMapper jsonMapper) {
		this.gateway = gateway;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
	}

	/**
	 * @throws RecognitionFailedException 호출 실패(AI 코드 그대로) 또는 PARSE_FAILED
	 */
	public ReceiptParseResult recognize(Long householdId, Long userId, ReceiptImageType type, byte[] image) {
		UserMessage user = UserMessage.builder()
			.text("이 영수증을 읽어 주세요.")
			.media(Media.builder().mimeType(type.mimeType()).data(image).build())
			.build();
		return recognize(householdId, userId, properties.receiptModel(), user);
	}

	/** 모델과 입력(사진 또는 OCR 글자)을 바꿔 비교할 수 있게 나눠 둔다 (ReceiptRecognizerLlmTest) */
	ReceiptParseResult recognize(Long householdId, Long userId, String model, UserMessage user) {
		boolean compact = properties.provider() == AiProvider.OLLAMA;
		String outputSchema = jsonMapper.writeValueAsString(schema(compact));
		ChatOptions options = properties.provider().structuredOptions(model, MAX_TOKENS, outputSchema);
		Prompt prompt = new Prompt(List.of(new SystemMessage(compact ? COMPACT_PROMPT : SYSTEM_PROMPT), user), options);

		ChatResponse response;
		try {
			response = gateway.call(new AiRequest(AiFeature.RECEIPT, householdId, userId, model, prompt));
		}
		catch (AiCallException ex) {
			throw new RecognitionFailedException(ex.getCode(), ex);
		}
		return parse(response);
	}

	ReceiptParseResult parse(ChatResponse response) {
		String text = response.getResult() == null ? null : response.getResult().getOutput().getText();
		if (text == null || text.isBlank()) {
			throw new RecognitionFailedException("PARSE_FAILED", null);
		}
		try {
			return jsonMapper.readValue(stripCodeFence(text), ReceiptParseResult.class);
		}
		catch (JacksonException ex) {
			log.warn("영수증 인식 결과를 JSON으로 읽지 못함: {}", ex.getOriginalMessage());
			throw new RecognitionFailedException("PARSE_FAILED", ex);
		}
	}

	/** 구조화 출력이면 순수 JSON이 오지만, 모델을 바꿨을 때를 대비해 ```json 감싸기를 벗긴다 */
	static String stripCodeFence(String text) {
		String trimmed = text.strip();
		if (trimmed.startsWith("```")) {
			int firstLineEnd = trimmed.indexOf('\n');
			int end = trimmed.lastIndexOf("```");
			if (firstLineEnd > 0 && end > firstLineEnd) {
				return trimmed.substring(firstLineEnd + 1, end).strip();
			}
		}
		return trimmed;
	}

	/**
	 * 구조화 출력은 모든 속성을 required로, additionalProperties는 false로 둬야 한다.
	 * compact면 분류·식품 여부·단가 칸을 뺀다 (로컬 모델)
	 */
	static Map<String, Object> schema(boolean compact) {
		Map<String, Object> line = new LinkedHashMap<>();
		line.put("rawName", Map.of("type", "string"));
		line.put("name", Map.of("type", "string"));
		line.put("category", Map.of("type", "string", "enum", names(ItemCategory.values())));
		line.put("quantity", Map.of("type", "number"));
		line.put("unit", Map.of("type", "string", "enum", names(QuantityUnit.values())));
		line.put("unitPrice", Map.of("type", List.of("number", "null")));
		line.put("amount", Map.of("type", "number"));
		line.put("food", Map.of("type", "boolean"));
		if (compact) {
			JUDGEMENT_FIELDS.forEach(line::remove);
		}

		Map<String, Object> root = new LinkedHashMap<>();
		root.put("storeName", Map.of("type", List.of("string", "null")));
		root.put("purchasedOn", Map.of("type", List.of("string", "null"), "description", "YYYY-MM-DD"));
		root.put("totalAmount", Map.of("type", List.of("number", "null")));
		root.put("items", Map.of("type", "array", "items", object(line)));
		return object(root);
	}

	private static Map<String, Object> object(Map<String, Object> properties) {
		return Map.of("type", "object", "properties", properties, "required", List.copyOf(properties.keySet()),
				"additionalProperties", false);
	}

	private static List<String> names(Enum<?>[] values) {
		return Arrays.stream(values).map(Enum::name).toList();
	}

	/** 인식 실패. {@code code}는 receipts.failure_reason에 그대로 저장한다 */
	public static class RecognitionFailedException extends RuntimeException {

		private final String code;

		RecognitionFailedException(String code, Throwable cause) {
			super(code, cause);
			this.code = code;
		}

		public String getCode() {
			return code;
		}

	}

}
