package com.fridgebot.stats;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StatsService {

	static final int DEFAULT_MONTHS = 6;

	static final int MAX_MONTHS = 12;

	private final HouseholdService householdService;

	private final JdbcClient jdbc;

	private final Clock clock;

	/** 이번 달(한국 시간)까지 최근 months달. 달은 한국 시간으로 나눈다 */
	@Transactional(readOnly = true)
	public MonthlyStats monthly(Long userId, Integer months) {
		Long householdId = householdService.requireHouseholdId(userId);
		int count = months == null ? DEFAULT_MONTHS : Math.clamp(months, 1, MAX_MONTHS);
		YearMonth last = YearMonth.from(TimeConfig.today(clock));
		YearMonth first = last.minusMonths(count - 1L);

		Map<String, Spending> spending = new HashMap<>();
		jdbc.sql("""
				select to_char(r.purchased_on, 'YYYY-MM') as month, count(*) as receipts,
				       sum(coalesce(r.total_amount,
				                    (select coalesce(sum(i.amount), 0) from receipt_items i where i.receipt_id = r.id))) as amount
				from receipts r
				where r.household_id = :householdId and r.status = 'CONFIRMED'
				  and r.purchased_on >= :from and r.purchased_on < :to
				group by 1""")
			.param("householdId", householdId)
			.param("from", first.atDay(1))
			.param("to", last.plusMonths(1).atDay(1))
			.query((rs, n) -> spending.put(rs.getString("month"),
					new Spending(rs.getBigDecimal("amount"), rs.getLong("receipts"))))
			.list();

		Map<String, Usage> usage = new HashMap<>();
		jdbc.sql("""
				select to_char(e.created_at at time zone 'Asia/Seoul', 'YYYY-MM') as month,
				       count(*) filter (where e.type = 'CONSUME') as consumed,
				       count(*) filter (where e.type = 'DISCARD') as discarded,
				       count(*) filter (where e.type = 'DISCARD' and e.reason = 'EXPIRED') as expired
				from inventory_events e join inventory_items i on i.id = e.item_id
				where i.household_id = :householdId and e.type in ('CONSUME', 'DISCARD')
				  and e.created_at >= :from and e.created_at < :to
				group by 1""")
			.param("householdId", householdId)
			.param("from", Timestamp.from(first.atDay(1).atStartOfDay(TimeConfig.APP_ZONE).toInstant()))
			.param("to", Timestamp.from(last.plusMonths(1).atDay(1).atStartOfDay(TimeConfig.APP_ZONE).toInstant()))
			.query((rs, n) -> usage.put(rs.getString("month"),
					new Usage(rs.getLong("consumed"), rs.getLong("discarded"), rs.getLong("expired"))))
			.list();

		List<MonthlyStats.Month> result = new ArrayList<>();
		for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
			Spending s = spending.getOrDefault(m.toString(), Spending.NONE);
			Usage u = usage.getOrDefault(m.toString(), Usage.NONE);
			result.add(MonthlyStats.Month.of(m, s.amount, s.receipts, u.consumed, u.discarded, u.expired));
		}
		return new MonthlyStats(result);
	}

	private record Spending(BigDecimal amount, long receipts) {
		static final Spending NONE = new Spending(BigDecimal.ZERO, 0);
	}

	private record Usage(long consumed, long discarded, long expired) {
		static final Usage NONE = new Usage(0, 0, 0);
	}

}
