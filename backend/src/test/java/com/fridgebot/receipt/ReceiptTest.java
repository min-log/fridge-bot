package com.fridgebot.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.fridgebot.common.ApiException;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.receipt.Receipt.VersionConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ReceiptTest {

	static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");

	Receipt receipt() {
		Receipt receipt = new Receipt(1L, 2L, "1/a.jpg", "a".repeat(64));
		ReflectionTestUtils.setField(receipt, "version", 0L);
		ReflectionTestUtils.setField(receipt, "updatedAt", NOW);
		return receipt;
	}

	static ReceiptLine line(String name, String amount) {
		return new ReceiptLine(name, name, ItemCategory.ETC, BigDecimal.ONE, QuantityUnit.PIECE, null,
				new BigDecimal(amount), false);
	}

	@Test
	void cancelStopsOnlyWhileReading() {
		Receipt uploaded = receipt();
		assertThat(uploaded.cancel()).isTrue();
		assertThat(uploaded.getStatus()).isEqualTo(ReceiptStatus.FAILED);
		assertThat(uploaded.getFailureReason()).isEqualTo(Receipt.CANCELLED);
		assertThat(uploaded.startParsing()).as("멈춘 영수증은 읽기 시작하지 않는다").isFalse();

		Receipt parsing = receipt();
		parsing.startParsing();
		assertThat(parsing.cancel()).isTrue();
		assertThat(parsing.canRetry(NOW)).as("다시 읽을 수 있다").isTrue();

		Receipt parsed = receipt();
		parsed.startParsing();
		parsed.parsed("마트", LocalDate.of(2026, 12, 1), new BigDecimal("3000"), List.of(line("우유", "3000")));
		assertThat(parsed.cancel()).as("이미 읽은 영수증은 그대로").isFalse();
		assertThat(parsed.getStatus()).isEqualTo(ReceiptStatus.PARSED);
	}

	@Test
	void parsesOnlyOnceFromUploaded() {
		Receipt receipt = receipt();

		assertThat(receipt.startParsing()).isTrue();
		assertThat(receipt.getStatus()).isEqualTo(ReceiptStatus.PARSING);
		assertThat(receipt.startParsing()).as("이미 다른 작업이 맡은 영수증").isFalse();

		receipt.parsed("마트", LocalDate.of(2026, 12, 1), new BigDecimal("3000"), List.of(line("우유", "3000")));
		assertThat(receipt.getStatus()).isEqualTo(ReceiptStatus.PARSED);
		assertThat(receipt.getItems()).extracting(ReceiptItem::getLineNo).containsExactly(1);
	}

	@Test
	void onlyFailedOrStuckReceiptsCanBeRetried() {
		Receipt receipt = receipt();
		receipt.startParsing();
		assertThat(receipt.canRetry(NOW.plusSeconds(60))).as("인식 중").isFalse();
		assertThat(receipt.canRetry(NOW.plus(Receipt.STUCK_AFTER).plusSeconds(1))).as("인식 중 멈춤").isTrue();

		receipt.failed("AI_TIMEOUT");
		receipt.retry(NOW);
		assertThat(receipt.getStatus()).isEqualTo(ReceiptStatus.UPLOADED);
		assertThat(receipt.getFailureReason()).isNull();

		receipt.startParsing();
		receipt.parsed(null, null, null, List.of(line("우유", "1000")));
		assertThatThrownBy(() -> receipt.retry(NOW)).isInstanceOfSatisfying(ApiException.class,
				ex -> assertThat(ex.getCode()).isEqualTo("RECEIPT_NOT_RETRYABLE"));
	}

	@Test
	void warnsWhenItemsTotalDiffersMoreThanFivePercent() {
		Receipt receipt = receipt();
		receipt.parsed(null, null, new BigDecimal("10000"), List.of(line("a", "6000"), line("b", "3500")));
		assertThat(receipt.itemsTotal()).isEqualByComparingTo("9500");
		assertThat(receipt.totalMismatch()).as("정확히 5%").isFalse();

		receipt.parsed(null, null, new BigDecimal("10000"), List.of(line("a", "6000"), line("b", "3400")));
		assertThat(receipt.totalMismatch()).as("6%").isTrue();

		receipt.parsed(null, null, null, List.of(line("a", "6000")));
		assertThat(receipt.totalMismatch()).as("합계를 못 읽음").isFalse();
	}

	@Test
	void editRequiresCurrentVersionAndFinishedRecognition() {
		Receipt receipt = receipt();
		assertThatThrownBy(() -> receipt.edit(0L, null, null, null, List.of(line("a", "1")), NOW)).as("인식 전")
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("RECEIPT_NOT_EDITABLE"));

		receipt.startParsing();
		receipt.failed("PARSE_FAILED");
		assertThatThrownBy(() -> receipt.edit(1L, null, null, null, List.of(line("a", "1")), NOW))
			.isInstanceOf(VersionConflictException.class);
		assertThatThrownBy(() -> receipt.edit(0L, null, null, null, List.of(), NOW)).isInstanceOfSatisfying(
				ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("RECEIPT_ITEMS_REQUIRED"));

		receipt.edit(0L, "마트", null, null, List.of(line("직접 입력", "1000")), NOW);
		assertThat(receipt.getStatus()).as("실패한 영수증도 직접 입력하면 인식된 상태").isEqualTo(ReceiptStatus.PARSED);
		assertThat(receipt.getFailureReason()).isNull();
	}

	@Test
	void spendingIsTotalOrItemsSumWhenTotalUnreadable() {
		Receipt receipt = receipt();
		receipt.parsed(null, null, new BigDecimal("9000"), List.of(line("a", "6000"), line("b", "3500")));
		assertThat(receipt.spendingAmount()).as("할인 반영된 합계").isEqualByComparingTo("9000");
		receipt.parsed(null, null, null, List.of(line("a", "6000"), line("b", "3500")));
		assertThat(receipt.spendingAmount()).isEqualByComparingTo("9500");
	}

	@Test
	void confirmOnlyOnceAfterRecognitionWithCurrentVersion() {
		Receipt receipt = receipt();
		assertThatThrownBy(() -> receipt.confirm(0L, 2L, NOW, LocalDate.of(2026, 12, 2))).as("인식 전")
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("RECEIPT_NOT_CONFIRMABLE"));
		receipt.startParsing();
		receipt.failed("NO_ITEMS");
		assertThatThrownBy(() -> receipt.confirm(0L, 2L, NOW, LocalDate.of(2026, 12, 2))).as("인식 실패")
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("RECEIPT_NOT_CONFIRMABLE"));

		receipt.edit(0L, "마트", null, null, List.of(line("두부", "2500")), NOW);
		assertThatThrownBy(() -> receipt.confirm(1L, 2L, NOW, LocalDate.of(2026, 12, 2))).as("화면이 본 것과 다른 version")
			.isInstanceOf(VersionConflictException.class);

		assertThat(receipt.confirm(0L, 2L, NOW, LocalDate.of(2026, 12, 2))).isTrue();
		assertThat(receipt.getStatus()).isEqualTo(ReceiptStatus.CONFIRMED);
		assertThat(receipt.getPurchasedOn()).as("구매일을 못 읽었으면 확정한 날").isEqualTo(LocalDate.of(2026, 12, 2));
		assertThat(receipt.getConfirmedAt()).isEqualTo(NOW);
		assertThat(receipt.getConfirmedBy()).isEqualTo(2L);

		assertThat(receipt.confirm(0L, 3L, NOW.plusSeconds(5), LocalDate.of(2026, 12, 2))).as("다시 확정해도 바뀌지 않음").isFalse();
		assertThat(receipt.getConfirmedBy()).isEqualTo(2L);
		assertThat(receipt.canRetry(NOW)).isFalse();
		assertThatThrownBy(() -> receipt.edit(0L, null, null, null, List.of(line("a", "1")), NOW)).as("확정 뒤에는 고칠 수 없음")
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("RECEIPT_NOT_EDITABLE"));
	}

}
