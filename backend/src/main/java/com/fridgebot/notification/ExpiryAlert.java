package com.fridgebot.notification;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 한 사람에게 하루 한 번 보내는 유통기한 알림. 재료마다 따로 보내지 않고 한 알림으로 묶는다
 * (가구의 재료가 많으면 알림이 쏟아지므로).
 */
public record ExpiryAlert(Long userId, List<Entry> entries) {

	/** 알림 본문에 이름을 보여 줄 재료 수. 나머지는 "외 N개" */
	static final int SHOWN = 4;

	public record Entry(Long itemId, String name, long daysLeft, ExpiryStage stage) {

		String phrase() {
			return name + " " + switch ((int) daysLeft) {
				case 0 -> "오늘까지";
				case 1 -> "내일까지";
				default -> daysLeft + "일 남음";
			};
		}

	}

	/** 알림 대상이 되는 (재료, 받는 사람) 한 줄 */
	public record Candidate(Long itemId, Long userId, String name, LocalDate expiresOn) {
	}

	/**
	 * 받는 사람별 알림. 단계가 없는 재료(3일보다 많이 남았거나 지난 것)는 빠지고,
	 * 유통기한이 가까운 순서로 놓는다.
	 */
	public static List<ExpiryAlert> plan(LocalDate today, Collection<Candidate> candidates) {
		Map<Long, List<Entry>> byUser = new LinkedHashMap<>();
		for (Candidate c : candidates) {
			long daysLeft = ChronoUnit.DAYS.between(today, c.expiresOn());
			Optional<ExpiryStage> stage = ExpiryStage.of(daysLeft);
			if (stage.isEmpty()) {
				continue;
			}
			byUser.computeIfAbsent(c.userId(), id -> new ArrayList<>())
				.add(new Entry(c.itemId(), c.name(), daysLeft, stage.get()));
		}
		Comparator<Entry> order = Comparator.comparingLong(Entry::daysLeft).thenComparing(Entry::itemId);
		return byUser.entrySet()
			.stream()
			.map(e -> new ExpiryAlert(e.getKey(), e.getValue().stream().sorted(order).toList()))
			.toList();
	}

	/** 이미 같은 단계 알림을 받은 재료를 뺀다 */
	public ExpiryAlert only(Collection<Long> itemIds) {
		return new ExpiryAlert(userId, entries.stream().filter(e -> itemIds.contains(e.itemId())).toList());
	}

	public boolean isEmpty() {
		return entries.isEmpty();
	}

	public PushMessage message() {
		String title = entries.size() == 1 ? "유통기한이 다가와요"
				: "유통기한이 다가오는 재료 " + entries.size() + "개";
		String body = entries.stream().limit(SHOWN).map(Entry::phrase).collect(Collectors.joining(" · "));
		if (entries.size() > SHOWN) {
			body += " 외 " + (entries.size() - SHOWN) + "개";
		}
		return new PushMessage(title, body, "expiry", "/");
	}

}
