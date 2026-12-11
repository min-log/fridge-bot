package com.fridgebot.stats;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.List;

/**
 * 달마다 식비와 재고를 어떻게 썼는지 (설계 API 표의 통계, 기획 5. 성공 기준). 오래된 달부터 이번 달까지.
 *
 * @param months 달마다 한 줄. 기록이 없는 달도 0으로 넣는다
 */
public record MonthlyStats(List<Month> months) {

	/**
	 * @param spending 확정한 영수증의 구매일 기준 식비 (영수증 합계, 못 읽었으면 품목 금액 합)
	 * @param receipts 그달 확정한 영수증 수
	 * @param consumed 먹었어요(사용) 처리 건수
	 * @param discarded 버렸어요(폐기) 처리 건수
	 * @param expiredDiscarded 그중 유통기한이 지나 버린 건수
	 * @param discardPercent 폐기 / (사용 + 폐기), 반올림한 %. 둘 다 없으면 null
	 */
	public record Month(YearMonth month, BigDecimal spending, long receipts, long consumed, long discarded,
			long expiredDiscarded, Integer discardPercent) {

		public static Month of(YearMonth month, BigDecimal spending, long receipts, long consumed, long discarded,
				long expiredDiscarded) {
			return new Month(month, spending, receipts, consumed, discarded, expiredDiscarded,
					discardPercent(consumed, discarded));
		}

		static Integer discardPercent(long consumed, long discarded) {
			long total = consumed + discarded;
			if (total == 0) {
				return null;
			}
			return BigDecimal.valueOf(discarded * 100)
				.divide(BigDecimal.valueOf(total), 0, RoundingMode.HALF_UP)
				.intValueExact();
		}

	}

}
