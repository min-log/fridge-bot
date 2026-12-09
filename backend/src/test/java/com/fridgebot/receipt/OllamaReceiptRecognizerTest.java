package com.fridgebot.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.fridgebot.ai.AiGateway;
import com.fridgebot.ai.AiProperties;
import com.fridgebot.ai.AiProvider;
import com.fridgebot.ai.AiUsageLog;
import com.fridgebot.ai.AiUsageLogRepository;
import com.fridgebot.receipt.ReceiptRecognizer.RecognitionFailedException;
import com.fridgebot.support.StubChatModel;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 로컬 Ollama 대신 HTTP 서버가 /api/chat 형식으로 답한다 (ADR 0023).
 * 실제 OllamaChatModel을 거쳐 사진·스키마가 요청에 실리는지, 실패가 고정 코드로 바뀌는지 본다.
 */
class OllamaReceiptRecognizerTest {

	static final String MODEL = "qwen2.5vl:7b";

	static final byte[] IMAGE = { 1, 2, 3, 4 };

	final JsonMapper jsonMapper = JsonMapper.builder().build();

	final AiUsageLogRepository logs = mock(AiUsageLogRepository.class);

	final AtomicReference<String> requestBody = new AtomicReference<>();

	volatile int status = 200;

	volatile String reply = StubChatModel.DEFAULT_RECEIPT;

	volatile boolean hang;

	final CountDownLatch received = new CountDownLatch(1);

	HttpServer server;

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api/chat", exchange -> {
			requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			received.countDown();
			if (hang) {
				try {
					Thread.sleep(Duration.ofSeconds(30));
				}
				catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
			}
			byte[] body = (status == 200 ? chatResponse(reply) : "{\"error\":\"model '" + MODEL + "' not found\"}")
				.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(status, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		when(logs.sumCostSince(any())).thenReturn(BigDecimal.ZERO);
	}

	@AfterEach
	void stopServer() {
		server.stop(0);
	}

	@Test
	void sendsPhotoAndSchemaAndReadsStructuredReply() {
		ReceiptParseResult result = recognizer("http://127.0.0.1:" + server.getAddress().getPort())
			.recognize(1L, 2L, ReceiptImageType.JPEG, IMAGE);

		assertThat(result.storeName()).isEqualTo("동네마트");
		assertThat(result.lines()).extracting(ReceiptLine::name).containsExactly("우유", "두부", "봉투");

		JsonNode sent = jsonMapper.readTree(requestBody.get());
		assertThat(sent.get("model").asString()).isEqualTo(MODEL);
		assertThat(sent.get("stream").asBoolean()).isFalse();
		assertThat(sent.get("format").get("required").toString()).contains("items", "totalAmount");
		// 로컬 모델에게는 분류·식품 여부·단가를 묻지 않는다 (ADR 0024)
		assertThat(sent.get("format").toString()).doesNotContain("category", "unitPrice", "\"food\"");
		assertThat(sent.get("messages").get(0).get("content").asString()).isEqualTo(ReceiptRecognizer.COMPACT_PROMPT);
		assertThat(sent.get("options").get("num_ctx").asInt()).isEqualTo(8_192);
		assertThat(sent.get("keep_alive").asString()).isEqualTo("30m");
		assertThat(sent.get("options").get("temperature").asDouble()).isZero();
		JsonNode user = sent.get("messages").get(1);
		assertThat(user.get("images").get(0).asString()).isEqualTo(Base64.getEncoder().encodeToString(IMAGE));

		ArgumentCaptor<AiUsageLog> saved = ArgumentCaptor.forClass(AiUsageLog.class);
		verify(logs).save(saved.capture());
		assertThat(saved.getValue().isSuccess()).isTrue();
		assertThat(saved.getValue().getModel()).isEqualTo(MODEL);
		assertThat(saved.getValue().getInputTokens()).isEqualTo(1200);
		assertThat(saved.getValue().getCostUsd()).as("로컬 모델은 비용 0").isEqualByComparingTo("0");
	}

	@Test
	void modelNotPulledIsRejected() {
		status = 404;

		assertThatThrownBy(() -> recognizer("http://127.0.0.1:" + server.getAddress().getPort())
			.recognize(1L, 2L, ReceiptImageType.JPEG, IMAGE))
			.isInstanceOfSatisfying(RecognitionFailedException.class,
					ex -> assertThat(ex.getCode()).isEqualTo("AI_REJECTED"));
	}

	@Test
	void ollamaNotRunningIsTimeout() throws IOException {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0)) {
			closedPort = socket.getLocalPort();
		}

		assertThatThrownBy(() -> recognizer("http://127.0.0.1:" + closedPort)
			.recognize(1L, 2L, ReceiptImageType.JPEG, IMAGE))
			.isInstanceOfSatisfying(RecognitionFailedException.class,
					ex -> assertThat(ex.getCode()).isEqualTo("AI_TIMEOUT"));
	}

	@Test
	void interruptingTheReadingThreadCutsTheCallWithoutRetry() throws Exception {
		hang = true;
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		Thread reading = new Thread(() -> {
			try {
				recognizer("http://127.0.0.1:" + server.getAddress().getPort()).recognize(1L, 2L,
						ReceiptImageType.JPEG, IMAGE);
			}
			catch (Throwable ex) {
				thrown.set(ex);
			}
		});
		reading.start();
		assertThat(received.await(10, TimeUnit.SECONDS)).isTrue();

		reading.interrupt();
		reading.join(Duration.ofSeconds(3));

		assertThat(reading.isAlive()).as("응답을 기다리지 않고 바로 끝난다").isFalse();
		assertThat(thrown.get()).isInstanceOfSatisfying(RecognitionFailedException.class,
				ex -> assertThat(ex.getCode()).isEqualTo("AI_CANCELLED"));
	}

	private ReceiptRecognizer recognizer(String baseUrl) {
		// 운영 설정과 같게 Spring AI 재시도는 끄고 AiGateway만 재시도한다
		OllamaChatModel chatModel = OllamaChatModel.builder()
			.ollamaApi(OllamaApi.builder().baseUrl(baseUrl).build())
			.retryTemplate(new RetryTemplate(RetryPolicy.builder().maxRetries(0).build()))
			.build();
		AiProperties properties = new AiProperties(AiProvider.OLLAMA, MODEL, MODEL, "bge-m3", new BigDecimal("5"),
				List.of(Duration.ZERO, Duration.ZERO));
		AiGateway gateway = new AiGateway(chatModel,
				new StaticListableBeanFactory().getBeanProvider(EmbeddingModel.class), logs,
				mock(StringRedisTemplate.class), properties,
				Clock.systemUTC());
		return new ReceiptRecognizer(gateway, properties, jsonMapper);
	}

	private String chatResponse(String content) {
		return jsonMapper.writeValueAsString(Map.of("model", MODEL, "created_at", "2026-12-08T09:00:00Z",
				"message", Map.of("role", "assistant", "content", content), "done", true, "done_reason",
				"stop", "prompt_eval_count", 1200, "eval_count", 300));
	}

}
