package com.fridgebot.receipt;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fridgebot.ai.AiCallException;
import com.fridgebot.ai.AiFeature;
import com.fridgebot.ai.AiGateway;
import com.fridgebot.ai.AiProperties;
import com.fridgebot.ai.AiRequest;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 영수증 이미지를 Claude에 보내 구조화 출력(JSON 스키마)으로 품목을 받는다.
 * 호출 제한·재시도·사용량 기록은 {@link AiGateway}가 맡는다.
 */
@Slf4j
@Component
public class ReceiptRecognizer {

	/** 생각(thinking) 토큰도 여기에 포함된다. 영수증 한 장의 출력은 보통 수천 토큰 이내 */
	static final int MAX_TOKENS = 16_000;

	static final String SYSTEM_PROMPT = """
			한국 마트·편의점·시장 영수증 사진에서 구매 정보를 뽑는다. 결과는 냉장고 재고 앱에 들어간다.
			- rawName: 영수증에 적힌 품목명 그대로
			- name: 재고 목록에 쓸 짧고 일반적인 이름. 브랜드·용량·행사 문구는 뺀다 (예: "서울우유 1L" → "우유", "CJ 햇반 210g*3" → "햇반")
			- category: 정해진 값 중 가장 가까운 것. 애매하면 ETC
			- quantity·unit: 산 개수 또는 무게·부피. 묶음 상품은 개수 그대로 (예: 3입 → 3, PIECE). 모르면 1, PIECE
			- amount: 그 줄의 최종 금액(원). 할인·쿠폰 줄은 따로 만들지 말고 해당 품목 amount에서 뺀다
			- unitPrice: 영수증에 단가가 있으면 그 값, 없으면 null
			- food: 먹거나 마시는 것이면 true, 봉투·세제·생활용품이면 false
			- storeName: 가게 이름, purchasedOn: 구매일(YYYY-MM-DD), totalAmount: 최종 결제 금액. 읽을 수 없으면 null
			- 영수증이 아니거나 품목을 읽을 수 없으면 items를 빈 배열로 둔다. 보이지 않는 값을 지어내지 않는다
			""";

	private final AiGateway gateway;

	private final AiProperties properties;

	private final JsonMapper jsonMapper;

	private final String outputSchema;

	public ReceiptRecognizer(AiGateway gateway, AiProperties properties, JsonMapper jsonMapper) {
		this.gateway = gateway;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
		this.outputSchema = jsonMapper.writeValueAsString(schema());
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
		AnthropicChatOptions options = AnthropicChatOptions.builder()
			.model(model)
			.maxTokens(MAX_TOKENS)
			.outputSchema(outputSchema)
			.build();
		Prompt prompt = new Prompt(List.of(new SystemMessage(SYSTEM_PROMPT), user), options);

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

	/** 구조화 출력은 모든 속성을 required로, additionalProperties는 false로 둬야 한다 */
	static Map<String, Object> schema() {
		Map<String, Object> line = new LinkedHashMap<>();
		line.put("rawName", Map.of("type", "string"));
		line.put("name", Map.of("type", "string"));
		line.put("category", Map.of("type", "string", "enum", names(ItemCategory.values())));
		line.put("quantity", Map.of("type", "number"));
		line.put("unit", Map.of("type", "string", "enum", names(QuantityUnit.values())));
		line.put("unitPrice", Map.of("type", List.of("number", "null")));
		line.put("amount", Map.of("type", "number"));
		line.put("food", Map.of("type", "boolean"));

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
