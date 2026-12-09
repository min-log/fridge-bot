package com.fridgebot.receipt;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import com.fridgebot.auth.CurrentUserId;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.inventory.StorageLocation;
import com.fridgebot.receipt.ReceiptService.ConfirmItem;
import com.fridgebot.receipt.ReceiptService.ReceiptEdit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/receipts")
@RequiredArgsConstructor
public class ReceiptController {

	private final ReceiptService receiptService;

	/** 202: 인식은 비동기. 화면은 GET /api/receipts/{id}로 상태를 확인한다 */
	@PostMapping(consumes = "multipart/form-data")
	public ResponseEntity<ReceiptView.Accepted> upload(@CurrentUserId Long userId,
			@RequestPart("image") MultipartFile image) {
		return ResponseEntity.accepted().body(receiptService.upload(userId, image));
	}

	@GetMapping
	public List<ReceiptView.Summary> list(@CurrentUserId Long userId,
			@RequestParam(required = false) YearMonth month) {
		return receiptService.list(userId, month);
	}

	@GetMapping("/{id}")
	public ReceiptView get(@CurrentUserId Long userId, @PathVariable Long id) {
		return receiptService.get(userId, id);
	}

	/** 인식 결과를 통째로 바꾼다 (가게·날짜·합계·품목). 확정 전까지만 */
	@PutMapping("/{id}/items")
	public ReceiptView edit(@CurrentUserId Long userId, @PathVariable Long id,
			@Valid @RequestBody EditReceiptRequest request) {
		return receiptService.edit(userId, id, request.toEdit());
	}

	/** 확정: 고른 재료를 재고에 담고 지출로 잡는다. 다시 호출해도 결과가 같다 */
	@PostMapping("/{id}/confirm")
	public ReceiptView.Confirmed confirm(@CurrentUserId Long userId, @PathVariable Long id,
			@Valid @RequestBody ConfirmRequest request) {
		return receiptService.confirm(userId, id, request.version(),
				request.items()
					.stream()
					.map(i -> new ConfirmItem(i.name(), i.category(), i.quantity(), i.unit(), i.location(),
							i.expiresOn()))
					.toList());
	}

	@PostMapping("/{id}/retry")
	public ResponseEntity<ReceiptView.Accepted> retry(@CurrentUserId Long userId, @PathVariable Long id) {
		return ResponseEntity.accepted().body(receiptService.retry(userId, id));
	}

	/** 읽는 화면을 나가면 읽기를 멈춘다. 이미 끝났으면 아무것도 하지 않는다 */
	@PostMapping("/{id}/cancel")
	public ResponseEntity<Void> cancel(@CurrentUserId Long userId, @PathVariable Long id) {
		receiptService.cancel(userId, id);
		return ResponseEntity.noContent().build();
	}

	public record EditReceiptRequest(@NotNull Long version, @Size(max = 100) String storeName, LocalDate purchasedOn,
			@DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal totalAmount,
			@NotEmpty @Size(max = 200) List<@Valid @NotNull ItemRequest> items) {

		ReceiptEdit toEdit() {
			List<ReceiptLine> lines = items.stream()
				.map(item -> new ReceiptLine(
						item.rawName() == null || item.rawName().isBlank() ? item.name().strip()
								: item.rawName().strip(),
						item.name().strip(), item.category(), item.quantity(), item.unit(), item.unitPrice(),
						item.amount(), item.excluded()))
				.toList();
			return new ReceiptEdit(version, storeName, purchasedOn, totalAmount, lines);
		}

	}

	/** items가 비어 있으면 재고 없이 지출로만 잡는다 (생활용품만 산 영수증 등) */
	public record ConfirmRequest(@NotNull Long version,
			@NotNull @Size(max = 100) List<@Valid @NotNull ConfirmItemRequest> items) {
	}

	public record ConfirmItemRequest(@NotBlank @Size(max = 100) String name, @NotNull ItemCategory category,
			@NotNull @DecimalMin(value = "0.01") @Digits(integer = 8, fraction = 2) BigDecimal quantity,
			@NotNull QuantityUnit unit, @NotNull StorageLocation location, LocalDate expiresOn) {
	}

	public record ItemRequest(@Size(max = 100) String rawName, @NotBlank @Size(max = 100) String name,
			@NotNull ItemCategory category,
			@NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 2) BigDecimal quantity,
			@NotNull QuantityUnit unit,
			@DecimalMin(value = "0", inclusive = false) @Digits(integer = 10, fraction = 2) BigDecimal unitPrice,
			@NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 10, fraction = 2) BigDecimal amount,
			boolean excluded) {
	}

}
