package com.fridgebot.inventory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.fridgebot.auth.CurrentUserId;
import com.fridgebot.inventory.InventoryItem.Changes;
import com.fridgebot.inventory.InventoryService.NewItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/items")
@RequiredArgsConstructor
@Validated
public class InventoryController {

	private final InventoryService inventoryService;

	/** 기본은 보관 중(ACTIVE)인 재고를 유통기한이 가까운 순서로. */
	@GetMapping
	public List<InventoryItemView> list(@CurrentUserId Long userId,
			@RequestParam(required = false) ItemStatus status,
			@RequestParam(required = false) StorageLocation location,
			@RequestParam(required = false) @Min(0) @Max(365) Integer expiringWithinDays) {
		return inventoryService.list(userId, status, location, expiringWithinDays);
	}

	/** 이름·카테고리·보관 위치로 추정한 유통기한 (오늘 산 것으로 보고 계산) */
	@GetMapping("/expiry-estimate")
	public InventoryService.ExpiryEstimate expiryEstimate(@RequestParam(required = false) @Size(max = 100) String name,
			@RequestParam ItemCategory category, @RequestParam StorageLocation location) {
		return inventoryService.estimateExpiry(name, category, location);
	}

	@PostMapping
	public ResponseEntity<InventoryItemView> create(@CurrentUserId Long userId,
			@Valid @RequestBody CreateItemRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(inventoryService.create(userId, new NewItem(request.name(), request.category(), request.quantity(),
					request.unit(), request.location(), request.purchasedOn(), request.expiresOn())));
	}

	/** 재료 담기 화면에서 고른 여러 재료를 한 번에 담는다. 하나라도 잘못되면 아무것도 담지 않는다 */
	@PostMapping("/bulk")
	public ResponseEntity<List<InventoryItemView>> createAll(@CurrentUserId Long userId,
			@Valid @RequestBody BulkCreateRequest request) {
		List<NewItem> items = request.items()
			.stream()
			.map(i -> new NewItem(i.name(), i.category(), i.quantity(), i.unit(), i.location(), i.purchasedOn(),
					i.expiresOn()))
			.toList();
		return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.createAll(userId, items));
	}

	@GetMapping("/{id}")
	public InventoryItemView get(@CurrentUserId Long userId, @PathVariable Long id) {
		return inventoryService.get(userId, id);
	}

	@PatchMapping("/{id}")
	public InventoryItemView update(@CurrentUserId Long userId, @PathVariable Long id,
			@Valid @RequestBody UpdateItemRequest request) {
		return inventoryService.update(userId, id, request.version(), new Changes(request.name(), request.category(),
				request.quantity(), request.unit(), request.location(), request.expiresOn()));
	}

	@PostMapping("/{id}/consume")
	public InventoryItemView consume(@CurrentUserId Long userId, @PathVariable Long id,
			@Valid @RequestBody ConsumeRequest request) {
		return inventoryService.consume(userId, id, request.version(), request.quantity());
	}

	@PostMapping("/{id}/discard")
	public InventoryItemView discard(@CurrentUserId Long userId, @PathVariable Long id,
			@Valid @RequestBody DiscardRequest request) {
		return inventoryService.discard(userId, id, request.version(), request.reason());
	}

	/** 잘못 등록한 재고를 지운다. 버린 것(폐기)과 달리 통계에서 빠진다. */
	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@CurrentUserId Long userId, @PathVariable Long id,
			@RequestParam Long version) {
		inventoryService.delete(userId, id, version);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/{id}/events")
	public List<InventoryEventView> events(@CurrentUserId Long userId, @PathVariable Long id) {
		return inventoryService.events(userId, id);
	}

	public record CreateItemRequest(
			@NotBlank @Size(max = 100) String name,
			@NotNull ItemCategory category,
			@NotNull @DecimalMin(value = "0.01") @Digits(integer = 8, fraction = 2) BigDecimal quantity,
			@NotNull QuantityUnit unit,
			@NotNull StorageLocation location,
			LocalDate purchasedOn,
			LocalDate expiresOn) {
	}

	public record BulkCreateRequest(@NotNull @Size(min = 1, max = 30) List<@Valid @NotNull CreateItemRequest> items) {
	}

	public record UpdateItemRequest(
			@NotNull Long version,
			@Size(min = 1, max = 100) String name,
			ItemCategory category,
			@DecimalMin(value = "0.01") @Digits(integer = 8, fraction = 2) BigDecimal quantity,
			QuantityUnit unit,
			StorageLocation location,
			LocalDate expiresOn) {
	}

	public record ConsumeRequest(
			@NotNull Long version,
			@NotNull @DecimalMin(value = "0.01") @Digits(integer = 8, fraction = 2) BigDecimal quantity) {
	}

	public record DiscardRequest(@NotNull Long version, @NotNull DiscardReason reason) {
	}

}
