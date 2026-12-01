package com.fridgebot.receipt;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import com.fridgebot.ai.AiFeature;
import com.fridgebot.ai.AiGateway;
import com.fridgebot.common.ApiException;
import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.receipt.Receipt.VersionConflictException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReceiptService {

	static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

	private final ReceiptRepository receiptRepository;

	private final ReceiptImageStore imageStore;

	private final ReceiptUploadLock uploadLock;

	private final HouseholdService householdService;

	private final AiGateway aiGateway;

	private final ApplicationEventPublisher events;

	private final TransactionTemplate transaction;

	private final ReceiptProperties properties;

	private final Clock clock;

	/**
	 * 이미지를 저장하고 인식은 커밋 뒤 비동기로 시작한다 (202).
	 * 순서: 형식·크기 검사 → 같은 이미지 확인 → 동시 업로드 잠금 → 하루 제한 → 저장
	 */
	public ReceiptView.Accepted upload(Long userId, MultipartFile file) {
		Long householdId = householdService.requireHouseholdId(userId);
		byte[] bytes = readImage(file);
		ReceiptImageType type = ReceiptImageType.detect(bytes)
			.orElseThrow(() -> ApiException.badRequest("UNSUPPORTED_IMAGE_TYPE", "JPG, PNG, WebP 이미지만 올릴 수 있습니다."));
		String sha256 = sha256(bytes);
		rejectDuplicate(householdId, sha256);
		if (!uploadLock.tryLock(householdId, sha256)) {
			throw ApiException.conflict("RECEIPT_UPLOAD_IN_PROGRESS", "같은 영수증을 올리는 중입니다.");
		}
		try {
			rejectDuplicate(householdId, sha256);
			aiGateway.acquireDailyQuota(AiFeature.RECEIPT, userId);
			String path = imageStore.save(householdId, type, bytes);
			try {
				return transaction.execute(status -> {
					Receipt receipt = receiptRepository.saveAndFlush(new Receipt(householdId, userId, path, sha256));
					events.publishEvent(new ReceiptParseRequested(receipt.getId(), userId));
					return new ReceiptView.Accepted(receipt.getId(), receipt.getStatus());
				});
			}
			catch (RuntimeException ex) {
				imageStore.delete(path);
				if (ex instanceof DataIntegrityViolationException) {
					throw duplicate(householdId, sha256);
				}
				throw ex;
			}
		}
		finally {
			uploadLock.unlock(householdId, sha256);
		}
	}

	@Transactional(readOnly = true)
	public ReceiptView get(Long userId, Long receiptId) {
		return ReceiptView.of(find(userId, receiptId));
	}

	/** 올린 시각(한국 시간) 기준 그 달의 영수증. 최근 것부터 */
	@Transactional(readOnly = true)
	public List<ReceiptView.Summary> list(Long userId, YearMonth month) {
		Long householdId = householdService.requireHouseholdId(userId);
		YearMonth target = month == null ? YearMonth.from(TimeConfig.today(clock)) : month;
		Instant from = target.atDay(1).atStartOfDay(TimeConfig.APP_ZONE).toInstant();
		Instant to = target.plusMonths(1).atDay(1).atStartOfDay(TimeConfig.APP_ZONE).toInstant();
		return receiptRepository.findCreatedBetween(householdId, from, to)
			.stream()
			.map(ReceiptView.Summary::of)
			.toList();
	}

	@Transactional
	public ReceiptView edit(Long userId, Long receiptId, ReceiptEdit edit) {
		Receipt receipt = find(userId, receiptId);
		if (edit.purchasedOn() != null && edit.purchasedOn().isAfter(TimeConfig.today(clock))) {
			throw ApiException.badRequest("INVALID_PURCHASE_DATE", "구매일은 오늘 이후일 수 없습니다.");
		}
		try {
			receipt.edit(edit.version(), blankToNull(edit.storeName()), edit.purchasedOn(), edit.totalAmount(),
					edit.lines(), clock.instant());
		}
		catch (VersionConflictException ex) {
			throw ApiException.conflict("VERSION_CONFLICT", "다른 곳에서 먼저 바뀌었습니다. 최신 내용을 확인해 주세요.")
				.with("current", ReceiptView.of(receipt));
		}
		receiptRepository.flush();
		return ReceiptView.of(receipt);
	}

	public ReceiptView.Accepted retry(Long userId, Long receiptId) {
		ReceiptView.Accepted accepted = transaction.execute(status -> {
			Receipt receipt = find(userId, receiptId);
			receipt.retry(clock.instant());
			aiGateway.acquireDailyQuota(AiFeature.RECEIPT, userId);
			receiptRepository.flush();
			events.publishEvent(new ReceiptParseRequested(receipt.getId(), userId));
			return new ReceiptView.Accepted(receipt.getId(), receipt.getStatus());
		});
		return accepted;
	}

	// ---- 비동기 인식(ReceiptParseJob)이 쓰는 짧은 트랜잭션들 ----

	/** UPLOADED → PARSING. 이미 다른 작업이 맡았으면 비어 있음 */
	@Transactional
	public Optional<ParseTarget> beginParsing(Long receiptId) {
		return receiptRepository.findById(receiptId).filter(Receipt::startParsing).map(r -> new ParseTarget(r.getId(),
				r.getHouseholdId(), r.getImagePath()));
	}

	@Transactional
	public void completeParsing(Long receiptId, ReceiptParseResult result) {
		Receipt receipt = receiptRepository.findById(receiptId).orElseThrow();
		List<ReceiptLine> lines = result.lines();
		if (lines.isEmpty()) {
			receipt.failed("NO_ITEMS");
			return;
		}
		receipt.parsed(result.store(), result.purchasedOn(TimeConfig.today(clock)), result.total(), lines);
	}

	@Transactional
	public void failParsing(Long receiptId, String reason) {
		receiptRepository.findById(receiptId).ifPresent(receipt -> receipt.failed(reason));
	}

	public record ParseTarget(Long receiptId, Long householdId, String imagePath) {
	}

	/** 보관 기간이 지난 이미지 파일을 지운다. 인식 결과와 지출 기록은 남긴다 (매일 04:00) */
	@Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
	public void deleteExpiredImages() {
		Instant before = clock.instant().minus(properties.imageRetention());
		for (Receipt receipt : receiptRepository.findByCreatedAtBeforeAndImagePathIsNotNull(before)) {
			try {
				imageStore.delete(receipt.getImagePath());
				transaction.executeWithoutResult(status -> receiptRepository.findById(receipt.getId())
					.ifPresent(Receipt::imageDeleted));
			}
			catch (RuntimeException ex) {
				log.warn("영수증 이미지 삭제 실패 receiptId={}", receipt.getId(), ex);
			}
		}
	}

	private Receipt find(Long userId, Long receiptId) {
		Long householdId = householdService.requireHouseholdId(userId);
		return receiptRepository.findByIdAndHouseholdId(receiptId, householdId)
			.orElseThrow(() -> ApiException.notFound("RECEIPT_NOT_FOUND", "영수증을 찾을 수 없습니다."));
	}

	private void rejectDuplicate(Long householdId, String sha256) {
		if (receiptRepository.findByHouseholdIdAndImageSha256(householdId, sha256).isPresent()) {
			throw duplicate(householdId, sha256);
		}
	}

	private ApiException duplicate(Long householdId, String sha256) {
		ApiException ex = ApiException.conflict("DUPLICATE_RECEIPT", "이미 올린 영수증입니다.");
		receiptRepository.findByHouseholdIdAndImageSha256(householdId, sha256)
			.ifPresent(existing -> ex.with("receiptId", existing.getId()));
		return ex;
	}

	private static byte[] readImage(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw ApiException.badRequest("IMAGE_REQUIRED", "영수증 이미지를 올려 주세요.");
		}
		if (file.getSize() > MAX_IMAGE_BYTES) {
			throw imageTooLarge();
		}
		try {
			return file.getBytes();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	static ApiException imageTooLarge() {
		return new ApiException(HttpStatus.CONTENT_TOO_LARGE, "IMAGE_TOO_LARGE", "이미지는 10MB까지 올릴 수 있습니다.");
	}

	static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	/** 사용자가 고친 인식 결과 */
	public record ReceiptEdit(Long version, String storeName, LocalDate purchasedOn, java.math.BigDecimal totalAmount,
			List<ReceiptLine> lines) {
	}

}
