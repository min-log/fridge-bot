package com.fridgebot.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import com.fridgebot.notification.ExpiryAlert.Candidate;
import com.fridgebot.notification.ExpiryAlert.Entry;
import org.junit.jupiter.api.Test;

class ExpiryAlertTest {

	static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

	@Test
	void stageByDaysLeft() {
		assertThat(ExpiryStage.of(-1)).isEmpty();
		assertThat(ExpiryStage.of(0)).contains(ExpiryStage.D0);
		assertThat(ExpiryStage.of(1)).contains(ExpiryStage.D1);
		// 3일 남은 날을 놓쳤으면 2일 남은 날 D3로 한 번
		assertThat(ExpiryStage.of(2)).contains(ExpiryStage.D3);
		assertThat(ExpiryStage.of(3)).contains(ExpiryStage.D3);
		assertThat(ExpiryStage.of(4)).isEmpty();
	}

	@Test
	void planGroupsByUserAndSkipsItemsWithoutStage() {
		List<ExpiryAlert> alerts = ExpiryAlert.plan(TODAY, List.of(
				new Candidate(1L, 10L, "계란", TODAY.plusDays(3)),
				new Candidate(2L, 10L, "두부", TODAY),
				new Candidate(3L, 10L, "양파", TODAY.plusDays(4)),
				new Candidate(4L, 10L, "우유", TODAY.minusDays(1)),
				new Candidate(1L, 20L, "계란", TODAY.plusDays(3))));

		assertThat(alerts).extracting(ExpiryAlert::userId).containsExactly(10L, 20L);
		// 유통기한이 가까운 순서
		assertThat(alerts.getFirst().entries()).containsExactly(new Entry(2L, "두부", 0, ExpiryStage.D0),
				new Entry(1L, "계란", 3, ExpiryStage.D3));
		assertThat(alerts.get(1).entries()).extracting(Entry::itemId).containsExactly(1L);
	}

	@Test
	void planIsEmptyWhenNothingDue() {
		assertThat(ExpiryAlert.plan(TODAY, List.of(new Candidate(1L, 10L, "양파", TODAY.plusDays(10))))).isEmpty();
	}

	@Test
	void onlyKeepsUnsentItems() {
		ExpiryAlert alert = new ExpiryAlert(10L, List.of(new Entry(1L, "두부", 0, ExpiryStage.D0),
				new Entry(2L, "우유", 1, ExpiryStage.D1)));

		assertThat(alert.only(Set.of(2L)).entries()).extracting(Entry::name).containsExactly("우유");
		assertThat(alert.only(Set.of()).isEmpty()).isTrue();
	}

	@Test
	void messageForOneItem() {
		PushMessage message = new ExpiryAlert(10L, List.of(new Entry(1L, "두부", 1, ExpiryStage.D1))).message();

		assertThat(message).isEqualTo(new PushMessage("유통기한이 다가와요", "두부 내일까지", "expiry", "/"));
	}

	@Test
	void messageShowsFourNamesThenCount() {
		PushMessage message = new ExpiryAlert(10L, List.of(new Entry(1L, "두부", 0, ExpiryStage.D0),
				new Entry(2L, "우유", 1, ExpiryStage.D1), new Entry(3L, "계란", 2, ExpiryStage.D3),
				new Entry(4L, "애호박", 3, ExpiryStage.D3), new Entry(5L, "버섯", 3, ExpiryStage.D3),
				new Entry(6L, "시금치", 3, ExpiryStage.D3))).message();

		assertThat(message.title()).isEqualTo("유통기한이 다가오는 재료 6개");
		assertThat(message.body()).isEqualTo("두부 오늘까지 · 우유 내일까지 · 계란 2일 남음 · 애호박 3일 남음 외 2개");
	}

}
