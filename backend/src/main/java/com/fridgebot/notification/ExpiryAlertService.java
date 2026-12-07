package com.fridgebot.notification;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import com.fridgebot.common.TimeConfig;
import com.fridgebot.notification.ExpiryAlert.Candidate;
import com.fridgebot.notification.ExpiryAlert.Entry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 매일 09:00(한국 시간) 유통기한이 오늘~3일 뒤인 재료를 가구 구성원에게 알린다 (설계 2.4, ADR 0021).
 * 보내기 전에 (재료, 사람, 단계)를 notification_logs에 먼저 기록해, 작업이 두 번 돌아도 같은 알림을 다시 보내지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExpiryAlertService {

	private final JdbcClient jdbc;

	private final PushService pushService;

	private final Clock clock;

	@Scheduled(cron = "0 0 9 * * *", zone = "Asia/Seoul")
	public void sendDaily() {
		Result result = send(TimeConfig.today(clock));
		log.info("유통기한 알림 users={} items={} delivered={}", result.users(), result.items(), result.delivered());
	}

	/** 알림을 받은 사람 수, 알린 재료 수(사람마다 셈), 한 기기라도 받은 사람 수 */
	public record Result(int users, int items, int delivered) {
	}

	public Result send(LocalDate today) {
		int users = 0;
		int items = 0;
		int delivered = 0;
		for (ExpiryAlert planned : ExpiryAlert.plan(today, candidates(today))) {
			ExpiryAlert alert = planned.only(claim(planned));
			if (alert.isEmpty()) {
				continue;
			}
			users++;
			items += alert.entries().size();
			boolean ok = pushService.sendToUser(alert.userId(), alert.message()) > 0;
			if (ok) {
				delivered++;
				markDelivered(alert);
			}
		}
		return new Result(users, items, delivered);
	}

	/** 보관 중이고 유통기한이 오늘~3일 뒤인 재료 × 그 가구에서 알림을 켠 구성원 */
	private List<Candidate> candidates(LocalDate today) {
		return jdbc.sql("""
				select i.id, m.user_id, i.name, i.expires_on
				from inventory_items i
				join household_members m on m.household_id = i.household_id
				where i.status = 'ACTIVE'
				  and i.expires_on between :from and :to
				  and exists (select 1 from push_subscriptions s where s.user_id = m.user_id)
				order by m.user_id, i.expires_on, i.id""")
			.param("from", today)
			.param("to", today.plusDays(3))
			.query((rs, row) -> new Candidate(rs.getLong("id"), rs.getLong("user_id"), rs.getString("name"),
					rs.getObject("expires_on", LocalDate.class)))
			.list();
	}

	/** 아직 이 단계 알림을 받지 않은 재료만 기록하고 그 재료 ID를 돌려준다 */
	private List<Long> claim(ExpiryAlert alert) {
		OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
		List<Long> claimed = new ArrayList<>();
		for (Entry entry : alert.entries()) {
			int inserted = jdbc.sql("""
					insert into notification_logs (item_id, user_id, stage, sent_at)
					values (:item, :user, :stage, :now)
					on conflict (item_id, user_id, stage) do nothing""")
				.param("item", entry.itemId())
				.param("user", alert.userId())
				.param("stage", entry.stage().name())
				.param("now", now)
				.update();
			if (inserted == 1) {
				claimed.add(entry.itemId());
			}
		}
		return claimed;
	}

	private void markDelivered(ExpiryAlert alert) {
		for (Entry entry : alert.entries()) {
			jdbc.sql("""
					update notification_logs set success = true
					where item_id = :item and user_id = :user and stage = :stage""")
				.param("item", entry.itemId())
				.param("user", alert.userId())
				.param("stage", entry.stage().name())
				.update();
		}
	}

}
