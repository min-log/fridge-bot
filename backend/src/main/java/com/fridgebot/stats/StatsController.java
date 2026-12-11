package com.fridgebot.stats;

import com.fridgebot.auth.CurrentUserId;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class StatsController {

	private final StatsService statsService;

	/** 최근 months달(기본 6, 최대 12)의 달별 식비와 사용·폐기 건수, 폐기 비율 */
	@GetMapping("/monthly")
	public MonthlyStats monthly(@CurrentUserId Long userId, @RequestParam(required = false) Integer months) {
		return statsService.monthly(userId, months);
	}

}
