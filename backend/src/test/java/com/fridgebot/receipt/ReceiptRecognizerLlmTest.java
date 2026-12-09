package com.fridgebot.receipt;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.fridgebot.TestcontainersConfiguration;
import com.fridgebot.ai.AiProperties;
import com.fridgebot.ai.AiProvider;
import com.fridgebot.ingredient.IngredientCatalog;
import com.fridgebot.ai.AiUsageLog;
import com.fridgebot.ai.AiUsageLogRepository;
import com.fridgebot.receipt.ReceiptRecognizer.RecognitionFailedException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

/**
 * 실제 AI(Claude API 또는 AI_CHAT_PROVIDER=ollama면 로컬 Ollama)로 영수증을 인식하고,
 * 인식 방식(사진 / OCR 글자)과 모델을 나란히 비교한다.
 * 비용이 들거나 로컬 모델이 필요해 CI에서 빼고 손으로만 돌린다. 사용법은 tools/receipt-ocr/README.md.
 * <ul>
 * <li>RECEIPT_SAMPLES_DIR: 영수증 사진 폴더 (저장소 밖. 개인 정보라 저장소에 두지 않는다)</li>
 * <li>RECEIPT_COMPARE: 비교할 방식, 쉼표로 구분. {@code image:모델} 또는 {@code ocr:모델}.
 * 없으면 {@code image:AI_RECEIPT_MODEL} 하나만</li>
 * <li>ocr 방식은 사진 옆의 &lt;이름&gt;.ocr.txt를 읽는다 (tools/receipt-ocr로 미리 만든다)</li>
 * <li>정답 파일 &lt;이름&gt;.expected.json이 있으면 채점한다 ({@link ReceiptScore.Expected})</li>
 * </ul>
 * 결과는 build/receipt-compare/에 방식별 JSON과 report.md로 남는다 (영수증 내용이 들어 있어 커밋하지 않는다).
 */
@Tag("llm")
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ReceiptRecognizerLlmTest {

	static final String OCR_PROMPT = """
			아래는 영수증 사진을 OCR로 읽은 글자다. 위에서 아래 순서이고, 같은 줄에 있던 글자는 두 칸 띄어 이어 붙였다.
			OCR이 글자나 숫자를 잘못 읽었을 수 있으니 문맥으로 바로잡되, 글자에 없는 품목을 지어내지 않는다.

			<receipt>
			%s
			</receipt>
			""";

	static final Path OUT = Path.of("build/receipt-compare");

	@Autowired
	ReceiptRecognizer recognizer;

	@Autowired
	AiUsageLogRepository usageLogs;

	@Autowired
	AiProperties aiProperties;

	@Autowired
	JsonMapper jsonMapper;

	/** 앱이 저장할 때처럼 재료 목록으로 분류·식품 여부를 맞춘 뒤 채점한다 (ADR 0024) */
	@Autowired
	IngredientCatalog ingredientCatalog;

	record Mode(String input, String model) {

		static Mode parse(String value) {
			String[] parts = value.strip().split(":", 2);
			if (parts.length != 2 || !List.of("image", "ocr").contains(parts[0])) {
				throw new IllegalArgumentException("RECEIPT_COMPARE 형식: image:모델 또는 ocr:모델 (" + value + ")");
			}
			return new Mode(parts[0], parts[1]);
		}

		String label() {
			return input + "-" + model;
		}

	}

	/** 방식 하나의 누적 결과 */
	static final class Tally {

		int receipts;

		final Map<String, Integer> failures = new LinkedHashMap<>();

		int consistent;

		final List<ReceiptScore> scores = new ArrayList<>();

		int inputTokens;

		int outputTokens;

		BigDecimal cost = BigDecimal.ZERO;

		long latencyMs;

		int calls;

	}

	@Test
	void compareRecognitionModes() throws IOException {
		String dir = System.getenv("RECEIPT_SAMPLES_DIR");
		boolean keyReady = aiProperties.provider() == AiProvider.OLLAMA || System.getenv("ANTHROPIC_API_KEY") != null;
		assumeTrue(dir != null && keyReady, "RECEIPT_SAMPLES_DIR, ANTHROPIC_API_KEY(Claude일 때)가 없어 건너뜀");
		String compare = System.getenv("RECEIPT_COMPARE");
		List<Mode> modes = compare == null || compare.isBlank() ? List.of(new Mode("image", aiProperties.receiptModel()))
				: Arrays.stream(compare.split(",")).map(Mode::parse).toList();
		List<Path> images;
		try (Stream<Path> list = Files.list(Path.of(dir))) {
			images = list.filter(Files::isRegularFile)
				.filter(p -> p.getFileName().toString().matches("(?i).+\\.(jpe?g|png|webp)$"))
				.sorted()
				.toList();
		}
		Files.createDirectories(OUT);

		Map<Mode, Tally> tallies = new LinkedHashMap<>();
		modes.forEach(mode -> tallies.put(mode, new Tally()));
		for (Path image : images) {
			String stem = stem(image);
			ReceiptScore.Expected expected = readIfExists(image.resolveSibling(stem + ".expected.json"),
					ReceiptScore.Expected.class);
			for (Mode mode : modes) {
				run(image, stem, expected, mode, tallies.get(mode));
			}
		}

		String report = report(images.size(), tallies);
		Files.writeString(OUT.resolve("report.md"), report);
		System.out.printf("%n%s%n결과 파일: %s%n", report, OUT.toAbsolutePath());
	}

	private void run(Path image, String stem, ReceiptScore.Expected expected, Mode mode, Tally tally)
			throws IOException {
		UserMessage user = message(image, stem, mode);
		if (user == null) {
			tally.failures.merge("NO_INPUT", 1, Integer::sum);
			System.out.printf("%n== %s [%s]: 입력 파일이 없어 건너뜀%n", image.getFileName(), mode.label());
			return;
		}
		tally.receipts++;
		long lastLogId = lastLogId();
		ReceiptParseResult result = null;
		String failure = null;
		try {
			result = recognizer.recognize(null, null, mode.model(), user);
		}
		catch (RecognitionFailedException ex) {
			failure = ex.getCode();
			tally.failures.merge(failure, 1, Integer::sum);
		}
		for (AiUsageLog log : usageLogs.findAll()) {
			if (log.getId() > lastLogId) {
				tally.calls++;
				tally.inputTokens += log.getInputTokens();
				tally.outputTokens += log.getOutputTokens();
				tally.cost = tally.cost.add(log.getCostUsd());
				tally.latencyMs += log.getLatencyMs();
			}
		}
		if (result == null) {
			// 실패한 영수증도 정답 품목은 못 찾은 것으로 센다 (실패가 많은 방식이 정확도에서 유리해지지 않게)
			if (expected != null) {
				tally.scores.add(ReceiptScore.of(expected, new ReceiptParseResult(null, null, null, List.of())));
			}
			System.out.printf("%n== %s [%s]: 실패 %s%n", image.getFileName(), mode.label(), failure);
			return;
		}
		Files.writeString(OUT.resolve(stem + "." + mode.label() + ".json"),
				jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(result));

		List<ReceiptLine> lines = result.lines(ingredientCatalog);
		BigDecimal itemsTotal = lines.stream().map(ReceiptLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
		if (result.total() != null && result.total().compareTo(itemsTotal) == 0) {
			tally.consistent++;
		}
		System.out.printf("%n== %s [%s]%n가게: %s / 날짜: %s / 합계: %s / 품목 합: %s%n", image.getFileName(),
				mode.label(), result.store(), result.purchasedOn(), result.total(), itemsTotal);
		lines.forEach(line -> System.out.printf("  %-24s → %-10s %-10s %6s %-5s %8s%s%n", line.rawName(),
				line.name(), line.category(), line.quantity(), line.unit(), line.amount(),
				line.excluded() ? " (재고 제외)" : ""));
		if (expected != null) {
			ReceiptScore score = ReceiptScore.of(expected, result, lines);
			tally.scores.add(score);
			System.out.printf("  채점: 품목 %d/%d (예측 %d줄), 이름 %d, 카테고리 %d/%d, 먹는 것 %d/%d, 합계 %s%n",
					score.matched(), score.expectedItems(), score.predictedItems(), score.nameMatched(),
					score.categoryMatched(), score.categoryChecked(), score.foodMatched(), score.foodChecked(),
					score.totalCorrect() ? "맞음" : "틀림");
		}
	}

	private UserMessage message(Path image, String stem, Mode mode) throws IOException {
		if (mode.input().equals("ocr")) {
			Path text = image.resolveSibling(stem + ".ocr.txt");
			if (!Files.exists(text)) {
				return null;
			}
			return UserMessage.builder().text(OCR_PROMPT.formatted(Files.readString(text).strip())).build();
		}
		byte[] bytes = Files.readAllBytes(image);
		ReceiptImageType type = ReceiptImageType.detect(bytes).orElse(null);
		if (type == null) {
			return null;
		}
		return UserMessage.builder()
			.text("이 영수증을 읽어 주세요.")
			.media(Media.builder().mimeType(type.mimeType()).data(bytes).build())
			.build();
	}

	static String report(int imageCount, Map<Mode, Tally> tallies) {
		StringBuilder out = new StringBuilder();
		out.append("## 영수증 인식 방식 비교 (사진 ").append(imageCount).append("장)\n\n");
		out.append("| 방식 | 성공 | 실패 | 품목 맞음 | 이름 | 카테고리 | 먹는 것 | 합계 맞음 | 품목 합=합계 | 장당 비용 | 장당 시간 | 장당 토큰(입력/출력) |\n");
		out.append("|---|---|---|---|---|---|---|---|---|---|---|---|\n");
		for (Map.Entry<Mode, Tally> entry : tallies.entrySet()) {
			Tally t = entry.getValue();
			int failed = t.failures.entrySet().stream().filter(e -> !e.getKey().equals("NO_INPUT"))
				.mapToInt(Map.Entry::getValue).sum();
			int succeeded = t.receipts - failed;
			List<ReceiptScore> s = t.scores;
			int expectedItems = s.stream().mapToInt(ReceiptScore::expectedItems).sum();
			int matched = s.stream().mapToInt(ReceiptScore::matched).sum();
			out.append("| ").append(entry.getKey().label())
				.append(" | ").append(succeeded)
				.append(" | ").append(failed == 0 ? "0" : failed + " " + t.failures)
				.append(" | ").append(ratio(matched, expectedItems))
				.append(" | ").append(ratio(s.stream().mapToInt(ReceiptScore::nameMatched).sum(), matched))
				.append(" | ").append(ratio(s.stream().mapToInt(ReceiptScore::categoryMatched).sum(),
						s.stream().mapToInt(ReceiptScore::categoryChecked).sum()))
				.append(" | ").append(ratio(s.stream().mapToInt(ReceiptScore::foodMatched).sum(),
						s.stream().mapToInt(ReceiptScore::foodChecked).sum()))
				.append(" | ").append(ratio((int) s.stream().filter(ReceiptScore::totalCorrect).count(), s.size()))
				.append(" | ").append(ratio(t.consistent, succeeded))
				.append(" | ").append(perReceipt(t.cost, t.receipts))
				.append(" | ").append(t.receipts == 0 ? "-" : String.format("%.1f초", t.latencyMs / 1000.0 / t.receipts))
				.append(" | ").append(t.receipts == 0 ? "-" : t.inputTokens / t.receipts + " / " + t.outputTokens / t.receipts)
				.append(" |\n");
		}
		out.append("\n품목 맞음: 정답 품목 중 금액이 같은 줄을 찾은 비율. 이름·카테고리·먹는 것은 찾은 품목 기준. ")
			.append("정답 파일이 있는 영수증만 채점한다. 시간은 재시도를 포함한 API 호출 시간이고 OCR 시간은 ocr-stats.json에 따로 있다.\n");
		return out.toString();
	}

	private static String ratio(int part, int whole) {
		return whole == 0 ? "-" : String.format("%d/%d (%.0f%%)", part, whole, part * 100.0 / whole);
	}

	private static String perReceipt(BigDecimal cost, int receipts) {
		return receipts == 0 ? "-" : "$" + cost.divide(BigDecimal.valueOf(receipts), 4, RoundingMode.HALF_UP);
	}

	private long lastLogId() {
		return usageLogs.findAll().stream().map(AiUsageLog::getId).max(Comparator.naturalOrder()).orElse(0L);
	}

	private <T> T readIfExists(Path path, Class<T> type) throws IOException {
		return Files.exists(path) ? jsonMapper.readValue(Files.readString(path), type) : null;
	}

	private static String stem(Path path) {
		String name = path.getFileName().toString();
		return name.substring(0, name.lastIndexOf('.'));
	}

}
