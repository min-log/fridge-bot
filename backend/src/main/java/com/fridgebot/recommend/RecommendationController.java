package com.fridgebot.recommend;

import com.fridgebot.auth.CurrentUserId;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 냉장고 재료로 만들 수 있는 메뉴 추천 (설계 2.6) */
@RestController
@RequiredArgsConstructor
public class RecommendationController {

	private final RecommendationService recommendationService;

	@GetMapping("/api/recommendations")
	public RecommendationViews.Result recommend(@CurrentUserId Long userId) {
		return recommendationService.recommend(userId);
	}

	/** 오늘 받은 추천을 다시 보여 준다 (홈). AI를 부르지 않는다 */
	@GetMapping("/api/recommendations/today")
	public RecommendationViews.Today today(@CurrentUserId Long userId) {
		return recommendationService.today(userId);
	}

}
