package com.fridgebot.support;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 통합 테스트용 ChatModel. 정해 둔 순서대로 답하거나 예외를 던지고, 받은 요청을 기록한다.
 * 정해 둔 답이 없으면 {@link #DEFAULT_RECEIPT}를 돌려준다.
 */
public class StubChatModel implements ChatModel {

	public static final String DEFAULT_RECEIPT = """
			{"storeName":"동네마트","purchasedOn":"2026-12-01","totalAmount":7300,
			 "items":[
			  {"rawName":"서울우유 1L","name":"우유","category":"DAIRY","quantity":1,"unit":"PIECE","unitPrice":null,"amount":2800,"food":true},
			  {"rawName":"국산콩두부 300g","name":"두부","category":"TOFU_BEAN","quantity":2,"unit":"PIECE","unitPrice":2000,"amount":4000,"food":true},
			  {"rawName":"봉투 20L","name":"봉투","category":"ETC","quantity":1,"unit":"PIECE","unitPrice":null,"amount":500,"food":false}
			 ]}""";

	private final Queue<Function<Prompt, ChatResponse>> script = new ConcurrentLinkedQueue<>();

	private final List<Prompt> prompts = new CopyOnWriteArrayList<>();

	public void reset() {
		script.clear();
		prompts.clear();
	}

	public StubChatModel thenReturn(String text) {
		script.add(prompt -> response(text, "end_turn"));
		return this;
	}

	public StubChatModel thenRespond(ChatResponse response) {
		script.add(prompt -> response);
		return this;
	}

	/** 도구를 부르는 답. arguments는 JSON */
	public StubChatModel thenCallTool(String name, String arguments) {
		script.add(prompt -> {
			AssistantMessage message = AssistantMessage.builder()
				.content("")
				.toolCalls(List.of(new AssistantMessage.ToolCall("call-" + prompts.size(), "function", name, arguments)))
				.build();
			return new ChatResponse(
					List.of(new Generation(message, ChatGenerationMetadata.builder().finishReason("tool_use").build())),
					ChatResponseMetadata.builder().usage(new DefaultUsage(800, 50)).model("stub").build());
		});
		return this;
	}

	/** 마지막으로 받은 요청에 들어 있는 도구 결과들 (오래된 것부터) */
	public List<String> toolResults() {
		return prompts.getLast()
			.getInstructions()
			.stream()
			.filter(m -> m instanceof org.springframework.ai.chat.messages.ToolResponseMessage)
			.flatMap(m -> ((org.springframework.ai.chat.messages.ToolResponseMessage) m).getResponses().stream())
			.map(org.springframework.ai.chat.messages.ToolResponseMessage.ToolResponse::responseData)
			.toList();
	}

	public StubChatModel thenThrow(RuntimeException ex) {
		script.add(prompt -> {
			throw ex;
		});
		return this;
	}

	/**
	 * 인터럽트될 때까지 답하지 않는다 (오래 걸리는 로컬 모델 흉내).
	 * 실제 HTTP 클라이언트처럼 인터럽트 표시를 남긴 채 예외를 던지고, 그때 latch를 연다
	 */
	public StubChatModel thenHangUntilInterrupted(java.util.concurrent.CountDownLatch interrupted) {
		script.add(prompt -> {
			try {
				Thread.sleep(java.time.Duration.ofSeconds(30));
				throw new IllegalStateException("인터럽트되지 않음");
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				interrupted.countDown();
				throw new org.springframework.web.client.ResourceAccessException("Request was interrupted");
			}
		});
		return this;
	}

	public List<Prompt> prompts() {
		return prompts;
	}

	@Override
	public ChatResponse call(Prompt prompt) {
		prompts.add(prompt);
		Function<Prompt, ChatResponse> next = script.poll();
		return next == null ? response(DEFAULT_RECEIPT, "end_turn") : next.apply(prompt);
	}

	public static ChatResponse response(String text, String finishReason) {
		Generation generation = new Generation(AssistantMessage.builder().content(text).build(),
				ChatGenerationMetadata.builder().finishReason(finishReason).build());
		return new ChatResponse(List.of(generation),
				ChatResponseMetadata.builder().usage(new DefaultUsage(1500, 400)).model("stub").build());
	}

	@TestConfiguration(proxyBeanMethods = false)
	public static class Config {

		@Bean
		@Primary
		StubChatModel stubChatModel() {
			return new StubChatModel();
		}

	}

}
