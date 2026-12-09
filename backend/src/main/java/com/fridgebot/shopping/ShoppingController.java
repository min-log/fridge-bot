package com.fridgebot.shopping;

import java.util.List;

import com.fridgebot.auth.CurrentUserId;
import com.fridgebot.shopping.ShoppingService.AddedFromRecipe;
import com.fridgebot.shopping.ShoppingService.ShoppingList;
import com.fridgebot.shopping.ShoppingService.Stored;
import com.fridgebot.shopping.ShoppingService.ToStore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 장보기 목록 (설계 2.9) */
@RestController
@RequiredArgsConstructor
@Validated
public class ShoppingController {

	private final ShoppingService shoppingService;

	@GetMapping("/api/shopping-items")
	public ShoppingList list(@CurrentUserId Long userId) {
		return shoppingService.list(userId);
	}

	@PostMapping("/api/shopping-items")
	public ResponseEntity<ShoppingItemView> add(@CurrentUserId Long userId, @Valid @RequestBody AddRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(shoppingService.add(userId, request.name(), request.amountText()));
	}

	/** 레시피에서 냉장고에 없는 재료를 담는다 (설계의 "요리하기") */
	@PostMapping("/api/recipes/{recipeId}/cook")
	public AddedFromRecipe addFromRecipe(@CurrentUserId Long userId, @PathVariable Long recipeId) {
		return shoppingService.addFromRecipe(userId, recipeId);
	}

	/** 샀음 체크 (냉장고에는 아직 넣지 않는다) */
	@PostMapping("/api/shopping-items/{id}/check")
	public ShoppingItemView check(@CurrentUserId Long userId, @PathVariable Long id,
			@Valid @RequestBody VersionRequest request) {
		return shoppingService.check(userId, id, request.version());
	}

	/** 산 것을 냉장고에 넣고 목록에서 지운다 */
	@PostMapping("/api/shopping-items/store")
	public Stored store(@CurrentUserId Long userId, @Valid @RequestBody StoreRequest request) {
		return shoppingService.store(userId,
				request.items().stream().map(i -> new ToStore(i.id(), i.version())).toList());
	}

	@PostMapping("/api/shopping-items/{id}/uncheck")
	public ShoppingItemView uncheck(@CurrentUserId Long userId, @PathVariable Long id,
			@Valid @RequestBody VersionRequest request) {
		return shoppingService.uncheck(userId, id, request.version());
	}

	@DeleteMapping("/api/shopping-items/{id}")
	public ResponseEntity<Void> delete(@CurrentUserId Long userId, @PathVariable Long id,
			@RequestParam Long version) {
		shoppingService.delete(userId, id, version);
		return ResponseEntity.noContent().build();
	}

	public record AddRequest(@NotBlank @Size(max = ShoppingItem.MAX_NAME) String name,
			@Size(max = 50) String amountText) {
	}

	public record StoreRequest(@NotEmpty @Size(max = 100) List<@Valid ItemVersion> items) {
	}

	public record ItemVersion(@NotNull Long id, @NotNull Long version) {
	}

	public record VersionRequest(@NotNull Long version) {
	}

}
