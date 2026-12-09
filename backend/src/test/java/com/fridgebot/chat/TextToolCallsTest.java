package com.fridgebot.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import com.fridgebot.support.StubChatModel;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import tools.jackson.databind.json.JsonMapper;

class TextToolCallsTest {

	static final Set<String> TOOLS = Set.of("searchInventory", "listExpiringItems");

	final JsonMapper json = JsonMapper.builder().build();

	@Test
	void turnsAToolCallWrittenAsTextIntoARealToolCall() {
		// 로컬 qwen2.5:7b가 실제로 쓴 답
		ChatResponse text = StubChatModel.response("냉장고 재고를 확인하겠습니다.\n\n{\"name\": \"searchInventory\", \"arguments\": {\"name\": \"\"}}",
				"stop");

		ChatResponse recovered = TextToolCalls.recover(text, TOOLS, json);

		assertThat(recovered.hasToolCalls()).isTrue();
		AssistantMessage.ToolCall call = recovered.getResult().getOutput().getToolCalls().getFirst();
		assertThat(call.name()).isEqualTo("searchInventory");
		assertThat(json.readTree(call.arguments()).get("name").asString()).isEmpty();
		assertThat(recovered.getResult().getOutput().getText()).isEmpty();
	}

	@Test
	void findsSeveralCallsInCodeFencesOrTagsAndAcceptsParametersOrStringArguments() {
		List<AssistantMessage.ToolCall> calls = TextToolCalls.find("""
				<tool_call>
				{"name": "listExpiringItems", "parameters": {"days": 3}}
				</tool_call>
				```json
				{"name":"searchInventory","arguments":"{\\"name\\":\\"계란 {큰 것}\\"}"}
				```""", TOOLS, json);

		assertThat(calls).extracting(AssistantMessage.ToolCall::name).containsExactly("listExpiringItems", "searchInventory");
		assertThat(calls.get(0).arguments()).isEqualTo("{\"days\":3}");
		assertThat(json.readTree(calls.get(1).arguments()).get("name").asString()).isEqualTo("계란 {큰 것}");
	}

	@Test
	void leavesOrdinaryAnswersAndUnknownToolsAlone() {
		ChatResponse answer = StubChatModel.response("계란이 {6개} 있어요. {\"name\": \"deleteAll\", \"arguments\": {}}", "stop");

		assertThat(TextToolCalls.recover(answer, TOOLS, json)).isSameAs(answer);
	}

}
