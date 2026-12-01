package com.fridgebot.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import com.fridgebot.TestcontainersConfiguration;
import com.fridgebot.ai.AiUsageLog;
import com.fridgebot.ai.AiUsageLogRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * 실제 Claude API로 영수증을 인식해 결과를 출력한다. 비용이 들어 CI에서 빼고 손으로만 돌린다.
 * <pre>
 * ANTHROPIC_API_KEY=... AI_RECEIPT_MODEL=claude-opus-5-5 RECEIPT_SAMPLES_DIR=~/receipts ./gradlew llmTest
 * </pre>
 * 영수증 사진은 개인 정보라 저장소에 두지 않는다. 환경변수가 없으면 건너뛴다.
 */
@Tag("llm")
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ReceiptRecognizerLlmTest {

	@Autowired
	ReceiptRecognizer recognizer;

	@Autowired
	AiUsageLogRepository usageLogs;

	@Test
	void recognizesSampleReceipts() throws IOException {
		String dir = System.getenv("RECEIPT_SAMPLES_DIR");
		assumeTrue(dir != null && System.getenv("ANTHROPIC_API_KEY") != null,
				"RECEIPT_SAMPLES_DIR, ANTHROPIC_API_KEY가 없어 건너뜀");
		List<Path> files;
		try (Stream<Path> list = Files.list(Path.of(dir))) {
			files = list.filter(Files::isRegularFile).sorted().toList();
		}

		for (Path file : files) {
			byte[] bytes = Files.readAllBytes(file);
			ReceiptImageType type = ReceiptImageType.detect(bytes).orElse(null);
			if (type == null) {
				System.out.printf("%n== %s: JPG/PNG/WebP가 아니라 건너뜀%n", file.getFileName());
				continue;
			}
			ReceiptParseResult result = recognizer.recognize(null, null, type, bytes);
			List<ReceiptLine> lines = result.lines();
			BigDecimal itemsTotal = lines.stream().map(ReceiptLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
			System.out.printf("%n== %s%n가게: %s / 날짜: %s / 합계: %s / 품목 합: %s%n", file.getFileName(),
					result.store(), result.purchasedOn(), result.total(), itemsTotal);
			lines.forEach(line -> System.out.printf("  %-24s → %-10s %-10s %6s %-5s %8s%s%n", line.rawName(),
					line.name(), line.category(), line.quantity(), line.unit(), line.amount(),
					line.excluded() ? " (재고 제외)" : ""));
			assertThat(lines).as(file.getFileName().toString()).isNotEmpty();
		}

		List<AiUsageLog> logs = usageLogs.findAll();
		System.out.printf("%n호출 %d회, 입력 %d 토큰, 출력 %d 토큰, 비용 $%s%n", logs.size(),
				logs.stream().mapToInt(AiUsageLog::getInputTokens).sum(),
				logs.stream().mapToInt(AiUsageLog::getOutputTokens).sum(),
				logs.stream().map(AiUsageLog::getCostUsd).reduce(BigDecimal.ZERO, BigDecimal::add));
	}

}
