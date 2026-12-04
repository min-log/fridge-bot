package com.fridgebot.spending;

import java.time.Clock;
import java.time.YearMonth;
import java.util.List;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.receipt.Receipt;
import com.fridgebot.receipt.ReceiptRepository;
import com.fridgebot.receipt.ReceiptStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SpendingService {

	private final ReceiptRepository receiptRepository;

	private final HouseholdService householdService;

	private final Clock clock;

	/** 그달(없으면 이번 달, 한국 시간)과 전월의 확정한 영수증으로 식비를 계산한다 */
	@Transactional(readOnly = true)
	public MonthlySpending monthly(Long userId, YearMonth month) {
		Long householdId = householdService.requireHouseholdId(userId);
		YearMonth target = month == null ? YearMonth.from(TimeConfig.today(clock)) : month;
		return MonthlySpending.of(target, confirmed(householdId, target), confirmed(householdId, target.minusMonths(1)));
	}

	private List<Receipt> confirmed(Long householdId, YearMonth month) {
		return receiptRepository.findWithItemsPurchasedBetween(householdId, ReceiptStatus.CONFIRMED, month.atDay(1),
				month.plusMonths(1).atDay(1));
	}

}
