package com.fridgebot.receipt;

import java.io.IOException;

import com.fridgebot.ai.AiConfig;
import com.fridgebot.receipt.ReceiptRecognizer.RecognitionFailedException;
import com.fridgebot.receipt.ReceiptService.ParseTarget;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 업로드·다시 시도가 커밋된 뒤 AI 스레드에서 영수증을 인식한다.
 * AI 호출은 DB 트랜잭션 밖에서 하고, 상태 변경만 짧은 트랜잭션으로 나눈다.
 * 어떤 실패든 FAILED + 사유로 끝내 PARSING에 멈추지 않게 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceiptParseJob {

	private final ReceiptService receiptService;

	private final ReceiptRecognizer recognizer;

	private final ReceiptImageStore imageStore;

	private final ReceiptParseRunning running;

	@Async(AiConfig.EXECUTOR)
	@TransactionalEventListener
	public void onParseRequested(ReceiptParseRequested event) {
		ParseTarget target = receiptService.beginParsing(event.receiptId()).orElse(null);
		if (target == null) {
			return;
		}
		try {
			ReceiptParseResult result;
			running.start(target.receiptId());
			try {
				result = recognize(target, event.userId());
			}
			finally {
				running.finish(target.receiptId());
			}
			receiptService.completeParsing(target.receiptId(), result);
		}
		catch (RecognitionFailedException ex) {
			receiptService.failParsing(target.receiptId(), ex.getCode());
		}
		catch (RuntimeException ex) {
			log.error("영수증 인식 중 예상하지 못한 오류 receiptId={}", target.receiptId(), ex);
			receiptService.failParsing(target.receiptId(), "INTERNAL_ERROR");
		}
	}

	private ReceiptParseResult recognize(ParseTarget target, Long userId) {
		if (target.imagePath() == null) {
			throw new RecognitionFailedException("IMAGE_MISSING", null);
		}
		ReceiptImageType type = ReceiptImageType.fromPath(target.imagePath())
			.orElseThrow(() -> new RecognitionFailedException("IMAGE_MISSING", null));
		byte[] image;
		try {
			image = imageStore.read(target.imagePath());
		}
		catch (IOException ex) {
			throw new RecognitionFailedException("IMAGE_MISSING", ex);
		}
		return recognizer.recognize(target.householdId(), userId, type, image);
	}

}
