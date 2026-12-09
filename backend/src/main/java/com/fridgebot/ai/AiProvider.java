package com.fridgebot.ai;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.tool.ToolCallback;

/**
 * AI를 어디서 부를지 (AI_CHAT_PROVIDER, ADR 0023).
 * 어느 쪽이든 {@link AiGateway}를 거치므로 호출 제한·재시도·사용량 기록은 같다.
 */
public enum AiProvider {

	/** Claude API. 운영 기본값 */
	ANTHROPIC {
		@Override
		public ChatOptions structuredOptions(String model, int maxTokens, String outputSchema) {
			return AnthropicChatOptions.builder().model(model).maxTokens(maxTokens).outputSchema(outputSchema).build();
		}

		@Override
		public ChatOptions toolOptions(String model, int maxTokens, List<ToolCallback> tools,
				Map<String, Object> toolContext) {
			return AnthropicChatOptions.builder()
				.model(model)
				.maxTokens(maxTokens)
				.toolCallbacks(tools)
				.toolContext(toolContext)
				.build();
		}

		@Override
		BigDecimal costUsd(String model, int inputTokens, int outputTokens) {
			return ModelPricing.costUsd(model, inputTokens, outputTokens);
		}
	},

	/** 내 컴퓨터에서 도는 Ollama. 사진이 밖으로 나가지 않고 비용이 들지 않는다. 로컬 실행용 */
	OLLAMA {
		/**
		 * 사진(최대 약 1,300토큰)·지시문(약 1,000토큰)·응답 JSON(품목 30개면 약 2,500토큰)이 들어갈 만큼.
		 * Ollama 기본값(4,096)이면 긴 영수증이 잘리고, 너무 크면 메모리를 더 잡아 느려진다
		 */
		static final int CONTEXT_TOKENS = 8_192;

		/** 첫 호출은 모델(약 6GB)을 메모리에 올리느라 수십 초가 더 든다. 기본 5분보다 오래 올려 둔다 */
		static final String KEEP_ALIVE = "30m";

		@Override
		public ChatOptions structuredOptions(String model, int maxTokens, String outputSchema) {
			return OllamaChatOptions.builder()
				.model(model)
				.numPredict(maxTokens)
				.numCtx(CONTEXT_TOKENS)
				.keepAlive(KEEP_ALIVE)
				// 작은 모델은 무작위성이 있으면 품목을 빼먹거나 지어내기 쉬워 가장 그럴듯한 답만 쓴다
				.temperature(0.0)
				.outputSchema(outputSchema)
				.build();
		}

		@Override
		public ChatOptions toolOptions(String model, int maxTokens, List<ToolCallback> tools,
				Map<String, Object> toolContext) {
			return OllamaChatOptions.builder()
				.model(model)
				.numPredict(maxTokens)
				.numCtx(CONTEXT_TOKENS)
				.keepAlive(KEEP_ALIVE)
				.temperature(0.0)
				.toolCallbacks(tools)
				.toolContext(toolContext)
				.build();
		}

		@Override
		BigDecimal costUsd(String model, int inputTokens, int outputTokens) {
			return BigDecimal.ZERO;
		}
	};

	/** JSON 스키마로 답을 받는 호출 옵션 */
	public abstract ChatOptions structuredOptions(String model, int maxTokens, String outputSchema);

	/**
	 * 도구를 쓸 수 있는 호출 옵션 (대화형 질의). toolContext는 모델에 보내지 않고 도구 실행에만 넘긴다.
	 * 도구 실행은 모델이 하지 않고 부르는 쪽이 한다 (Spring AI 2.0: ToolCallingManager)
	 */
	public abstract ChatOptions toolOptions(String model, int maxTokens, List<ToolCallback> tools,
			Map<String, Object> toolContext);

	/** 사용량 기록과 월 비용 상한에 쓰는 비용 */
	abstract BigDecimal costUsd(String model, int inputTokens, int outputTokens);

}
