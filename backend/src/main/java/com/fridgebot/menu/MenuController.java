package com.fridgebot.menu;

import com.fridgebot.auth.CurrentUserId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/menus")
@RequiredArgsConstructor
public class MenuController {

	private final MenuService menuService;

	/** 메뉴 찾기를 지금 쓸 수 있는지 (오늘 검색 한도를 다 썼으면 닫힌다) */
	@GetMapping("/status")
	public MenuViews.Status status() {
		return menuService.status();
	}

	/** "집들이 음식" 같은 질문 → 메뉴 후보 (우리 레시피가 있으면 그 번호) */
	@PostMapping("/search")
	public MenuViews.SearchResult search(@CurrentUserId Long userId, @Valid @RequestBody SearchRequest request) {
		return menuService.search(userId, request.question());
	}

	/** 메뉴 하나 → 우리 레시피, 새로 정리한 레시피, 또는 검색 링크만 */
	@PostMapping("/resolve")
	public MenuViews.Resolved resolve(@CurrentUserId Long userId, @Valid @RequestBody ResolveRequest request) {
		return menuService.resolve(userId, request.menuName());
	}

	public record SearchRequest(@NotBlank @Size(min = 2, max = 50) String question) {
	}

	public record ResolveRequest(@NotBlank @Size(min = 2, max = MenuAi.MAX_MENU_NAME) String menuName) {
	}

}
