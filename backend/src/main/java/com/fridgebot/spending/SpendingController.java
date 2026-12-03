package com.fridgebot.spending;

import java.time.YearMonth;

import com.fridgebot.auth.CurrentUserId;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/spending")
@RequiredArgsConstructor
public class SpendingController {

	private final SpendingService spendingService;

	/** 월 식비: 합계, 전월 대비, 분류별 합계, 영수증 목록. month 예: 2026-12 */
	@GetMapping
	public MonthlySpending monthly(@CurrentUserId Long userId, @RequestParam(required = false) YearMonth month) {
		return spendingService.monthly(userId, month);
	}

}
