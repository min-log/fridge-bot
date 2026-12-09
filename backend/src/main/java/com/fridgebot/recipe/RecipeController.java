package com.fridgebot.recipe;

import com.fridgebot.auth.CurrentUserId;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recipes")
@RequiredArgsConstructor
@Validated
public class RecipeController {

	private final RecipeService recipeService;

	/** 이름으로 찾기 (20개씩). 재료 중 몇 개가 냉장고에 있는지 함께 */
	@GetMapping
	public RecipeViews.Page search(@CurrentUserId Long userId,
			@RequestParam(defaultValue = "") @Size(max = 50) String q,
			@RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page) {
		return recipeService.search(userId, q, page);
	}

	/** 우리 가구가 찜한 레시피 (최근 찜한 것 먼저, 20개씩) */
	@GetMapping("/saved")
	public RecipeViews.Page saved(@CurrentUserId Long userId,
			@RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page) {
		return recipeService.saved(userId, page);
	}

	/** 찜하기. 여러 번 눌러도 한 번 */
	@PutMapping("/{id}/saved")
	public ResponseEntity<Void> save(@CurrentUserId Long userId, @PathVariable Long id) {
		recipeService.save(userId, id);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{id}/saved")
	public ResponseEntity<Void> unsave(@CurrentUserId Long userId, @PathVariable Long id) {
		recipeService.unsave(userId, id);
		return ResponseEntity.noContent().build();
	}

	/** 재료(냉장고에 있는지 포함)와 조리 단계 */
	@GetMapping("/{id}")
	public RecipeViews.Detail get(@CurrentUserId Long userId, @PathVariable Long id) {
		return recipeService.get(userId, id);
	}

	/** "별로였어요": AI가 정리한 레시피만 숨긴다 */
	@PostMapping("/{id}/report")
	public ResponseEntity<Void> report(@CurrentUserId Long userId, @PathVariable Long id) {
		recipeService.report(userId, id);
		return ResponseEntity.noContent().build();
	}

}
