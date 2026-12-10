package com.fridgebot.ai;

import java.time.YearMonth;

import com.fridgebot.auth.CurrentUserId;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai-usage")
@RequiredArgsConstructor
public class AiUsageController {

	private final AiUsageService aiUsageService;

	/** 우리 가구의 한 달 AI 사용량: 기능별·모델별 호출 수, 실패, 비용, 오늘 남은 횟수. month 예: 2026-12 */
	@GetMapping
	public AiUsage monthly(@CurrentUserId Long userId, @RequestParam(required = false) YearMonth month) {
		return aiUsageService.monthly(userId, month);
	}

}
