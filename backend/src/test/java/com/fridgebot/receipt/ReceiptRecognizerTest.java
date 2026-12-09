package com.fridgebot.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import com.fridgebot.receipt.ReceiptRecognizer.RecognitionFailedException;
import com.fridgebot.support.StubChatModel;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ReceiptRecognizerTest {

	ReceiptRecognizer recognizer = new ReceiptRecognizer(null, null, JsonMapper.builder().build());

	@Test
	@SuppressWarnings("unchecked")
	void schemaRequiresEveryPropertyAndNoExtras() {
		Map<String, Object> root = ReceiptRecognizer.schema(false);
		Map<String, Object> items = (Map<String, Object>) ((Map<String, Object>) root.get("properties")).get("items");
		Map<String, Object> line = (Map<String, Object>) items.get("items");

		for (Map<String, Object> object : List.of(root, line)) {
			assertThat(object.get("additionalProperties")).isEqualTo(false);
			assertThat((List<String>) object.get("required"))
				.containsExactlyInAnyOrderElementsOf(((Map<String, Object>) object.get("properties")).keySet());
		}
	}

	@Test
	@SuppressWarnings("unchecked")
	void compactSchemaAndPromptLeaveJudgementToRules() {
		Map<String, Object> items = (Map<String, Object>) ((Map<String, Object>) ReceiptRecognizer.schema(true)
			.get("properties")).get("items");
		Map<String, Object> line = (Map<String, Object>) items.get("items");

		assertThat(((Map<String, Object>) line.get("properties")).keySet()).containsExactly("rawName", "name",
				"quantity", "unit", "amount");
		assertThat((List<String>) line.get("required")).doesNotContainAnyElementsOf(ReceiptRecognizer.JUDGEMENT_FIELDS);
		assertThat(ReceiptRecognizer.COMPACT_PROMPT).doesNotContain("category", "food", "TOFU_BEAN")
			.contains("rawName", "amount", "purchasedOn");
		assertThat(ReceiptRecognizer.SYSTEM_PROMPT).contains("category", "food", "unitPrice");
	}

	@Test
	void readsStructuredOutputAndToleratesCodeFence() {
		ReceiptParseResult result = recognizer
			.parse(StubChatModel.response("```json\n" + StubChatModel.DEFAULT_RECEIPT + "\n```", "end_turn"));

		assertThat(result.storeName()).isEqualTo("동네마트");
		assertThat(result.lines()).extracting(ReceiptLine::name).containsExactly("우유", "두부", "봉투");
	}

	@Test
	void brokenJsonIsParseFailure() {
		assertThatThrownBy(() -> recognizer.parse(StubChatModel.response("{\"items\": [", "max_tokens")))
			.isInstanceOfSatisfying(RecognitionFailedException.class,
					ex -> assertThat(ex.getCode()).isEqualTo("PARSE_FAILED"));
		assertThatThrownBy(() -> recognizer.parse(StubChatModel.response("", "end_turn")))
			.isInstanceOf(RecognitionFailedException.class);
	}

}
