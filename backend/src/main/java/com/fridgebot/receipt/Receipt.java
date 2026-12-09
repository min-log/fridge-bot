package com.fridgebot.receipt;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.fridgebot.common.ApiException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** 영수증 한 장과 인식 결과. 상태 전이와 결과 검증 규칙을 여기에 모은다. */
@Entity
@Table(name = "receipts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Receipt {

	/** 품목 금액 합과 합계가 이 비율보다 많이 다르면 화면에 경고를 띄운다 */
	static final BigDecimal TOTAL_TOLERANCE = new BigDecimal("0.05");

	/** 인식 중 서버가 재시작되면 상태가 남는다. 이 시간이 지나면 다시 시도할 수 있게 한다 */
	static final Duration STUCK_AFTER = Duration.ofMinutes(10);

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long householdId;

	private Long uploadedBy;

	private String imagePath;

	@Column(nullable = false)
	private String imageSha256;

	private String storeName;

	private LocalDate purchasedOn;

	private BigDecimal totalAmount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ReceiptStatus status;

	private String failureReason;

	/** 사용자가 인식 결과를 고친 시각. 품목만 바뀌어도 이 값이 바뀌어 version이 올라간다 */
	private Instant editedAt;

	/** 확정한 시각. 이때부터 재고·지출에 반영된 영수증이다 */
	private Instant confirmedAt;

	private Long confirmedBy;

	@OneToMany(mappedBy = "receipt", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("lineNo")
	private List<ReceiptItem> items = new ArrayList<>();

	@Version
	private Long version;

	@CreationTimestamp
	private Instant createdAt;

	@UpdateTimestamp
	private Instant updatedAt;

	public Receipt(Long householdId, Long uploadedBy, String imagePath, String imageSha256) {
		this.householdId = householdId;
		this.uploadedBy = uploadedBy;
		this.imagePath = imagePath;
		this.imageSha256 = imageSha256;
		this.status = ReceiptStatus.UPLOADED;
	}

	/** 인식을 시작한다. 업로드 직후나 다시 시도한 직후에만 가능 */
	public boolean startParsing() {
		if (status != ReceiptStatus.UPLOADED) {
			return false;
		}
		status = ReceiptStatus.PARSING;
		return true;
	}

	public void parsed(String storeName, LocalDate purchasedOn, BigDecimal totalAmount, List<ReceiptLine> lines) {
		this.storeName = storeName;
		this.purchasedOn = purchasedOn;
		this.totalAmount = totalAmount;
		replaceItems(lines);
		this.status = ReceiptStatus.PARSED;
		this.failureReason = null;
	}

	/** 읽는 중에 사용자가 화면을 나가 멈춘 영수증의 실패 사유 */
	public static final String CANCELLED = "CANCELLED";

	/** 읽기를 멈춘다. 읽기 전이나 읽는 중일 때만이고, 이미 끝났으면 그대로 둔다 */
	public boolean cancel() {
		if (status != ReceiptStatus.UPLOADED && status != ReceiptStatus.PARSING) {
			return false;
		}
		failed(CANCELLED);
		return true;
	}

	public void failed(String reason) {
		this.status = ReceiptStatus.FAILED;
		this.failureReason = Objects.requireNonNull(reason);
	}

	/** 실패했거나, 인식 중 멈춘 채 오래 지났으면 다시 시도할 수 있다 */
	public boolean canRetry(Instant now) {
		return switch (status) {
			case FAILED -> true;
			case UPLOADED, PARSING -> updatedAt != null && updatedAt.plus(STUCK_AFTER).isBefore(now);
			case PARSED, CONFIRMED -> false;
		};
	}

	public void retry(Instant now) {
		if (!canRetry(now)) {
			throw ApiException.conflict("RECEIPT_NOT_RETRYABLE", "인식에 실패한 영수증만 다시 시도할 수 있습니다.");
		}
		this.status = ReceiptStatus.UPLOADED;
		this.failureReason = null;
	}

	/**
	 * 사용자가 인식 결과를 고친다. 인식에 실패한 영수증도 직접 입력하면 인식된 상태가 된다.
	 * 확정 전까지만 고칠 수 있다.
	 */
	public void edit(Long expectedVersion, String storeName, LocalDate purchasedOn, BigDecimal totalAmount,
			List<ReceiptLine> lines, Instant now) {
		if (!Objects.equals(version, expectedVersion)) {
			throw new VersionConflictException();
		}
		if (status != ReceiptStatus.PARSED && status != ReceiptStatus.FAILED) {
			throw ApiException.conflict("RECEIPT_NOT_EDITABLE", "인식이 끝난 영수증만 고칠 수 있습니다.");
		}
		if (lines.isEmpty()) {
			throw ApiException.badRequest("RECEIPT_ITEMS_REQUIRED", "품목이 하나 이상 있어야 합니다.");
		}
		parsed(storeName, purchasedOn, totalAmount, lines);
		this.editedAt = now;
	}

	/**
	 * 확인한 인식 결과를 확정한다. 인식이 끝난 영수증만, 화면이 본 version 그대로일 때만 가능하다.
	 * 이미 확정했으면 false: 같은 요청이 다시 와도(응답을 못 받고 다시 누름) 재고를 두 번 담지 않는다.
	 * 구매일을 못 읽었으면 확정한 날로 둔다 (담은 재고의 구매일, 식비 통계의 달과 맞춘다)
	 */
	public boolean confirm(Long expectedVersion, Long userId, Instant now, LocalDate today) {
		if (status == ReceiptStatus.CONFIRMED) {
			return false;
		}
		if (status != ReceiptStatus.PARSED) {
			throw ApiException.conflict("RECEIPT_NOT_CONFIRMABLE", "인식이 끝난 영수증만 확정할 수 있습니다.");
		}
		if (!Objects.equals(version, expectedVersion)) {
			throw new VersionConflictException();
		}
		this.status = ReceiptStatus.CONFIRMED;
		if (purchasedOn == null) {
			purchasedOn = Objects.requireNonNull(today);
		}
		this.confirmedAt = Objects.requireNonNull(now);
		this.confirmedBy = userId;
		return true;
	}

	public void imageDeleted() {
		this.imagePath = null;
	}

	/** 재고에 넣지 않는 품목(봉투 등)도 결제한 금액이라 합에 넣는다 */
	public BigDecimal itemsTotal() {
		return items.stream().map(ReceiptItem::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	/** 식비로 잡는 금액: 영수증 합계(할인 반영). 합계를 못 읽었으면 품목 금액 합 */
	public BigDecimal spendingAmount() {
		return totalAmount != null ? totalAmount : itemsTotal();
	}

	/** 품목 금액 합과 합계가 5%보다 많이 다르면 true. 합계를 못 읽었으면 판단하지 않는다 */
	public boolean totalMismatch() {
		if (totalAmount == null || items.isEmpty()) {
			return false;
		}
		if (totalAmount.signum() == 0) {
			return itemsTotal().signum() != 0;
		}
		BigDecimal diff = itemsTotal().subtract(totalAmount).abs();
		return diff.divide(totalAmount, 4, RoundingMode.HALF_UP).compareTo(TOTAL_TOLERANCE) > 0;
	}

	private void replaceItems(List<ReceiptLine> lines) {
		items.clear();
		for (int i = 0; i < lines.size(); i++) {
			items.add(new ReceiptItem(this, i + 1, lines.get(i)));
		}
	}

	public static class VersionConflictException extends RuntimeException {

		VersionConflictException() {
			super("version mismatch", null, false, false);
		}

	}

}
