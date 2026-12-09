package com.fridgebot.receipt;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 영수증 인식 결과를 사람이 만든 정답과 비교해 센다 (인식 방식 비교용, ReceiptRecognizerLlmTest).
 * 품목은 금액이 같은 줄끼리 짝짓고, 짝지은 줄에서 이름·카테고리·먹는 것 여부를 본다.
 */
record ReceiptScore(int expectedItems, int predictedItems, int matched, int nameMatched, int categoryChecked,
		int categoryMatched, int foodChecked, int foodMatched, boolean totalCorrect) {

	/** 정답 파일(&lt;사진 이름&gt;.expected.json) 모양. category·food는 비워 두면 채점하지 않는다 */
	record Expected(BigDecimal totalAmount, List<Item> items) {

		record Item(String name, String category, BigDecimal amount, Boolean food) {
		}

	}

	static ReceiptScore of(Expected expected, ReceiptParseResult result) {
		return of(expected, result, result.lines());
	}

	/** 앱이 저장하는 것과 같게 재료 목록 규칙까지 적용한 품목(lines)으로 채점할 때 */
	static ReceiptScore of(Expected expected, ReceiptParseResult result, List<ReceiptLine> lines) {
		List<ReceiptLine> remaining = new ArrayList<>(lines);
		int predicted = remaining.size();
		int matched = 0;
		int nameMatched = 0;
		int categoryChecked = 0;
		int categoryMatched = 0;
		int foodChecked = 0;
		int foodMatched = 0;
		for (Expected.Item item : expected.items()) {
			ReceiptLine line = take(remaining, item);
			if (line == null) {
				continue;
			}
			matched++;
			if (sameName(item.name(), line.name())) {
				nameMatched++;
			}
			if (item.category() != null) {
				categoryChecked++;
				if (item.category().equalsIgnoreCase(line.category().name())) {
					categoryMatched++;
				}
			}
			if (item.food() != null) {
				foodChecked++;
				if (item.food() == !line.excluded()) {
					foodMatched++;
				}
			}
		}
		boolean totalCorrect = expected.totalAmount() != null && result.total() != null
				&& expected.totalAmount().compareTo(result.total()) == 0;
		return new ReceiptScore(expected.items().size(), predicted, matched, nameMatched, categoryChecked,
				categoryMatched, foodChecked, foodMatched, totalCorrect);
	}

	/** 금액이 같은 줄 중 이름도 맞는 줄을 먼저 고른다. 고른 줄은 다시 쓰지 않는다 */
	private static ReceiptLine take(List<ReceiptLine> lines, Expected.Item item) {
		ReceiptLine sameAmount = null;
		for (ReceiptLine line : lines) {
			if (line.amount().compareTo(item.amount()) != 0) {
				continue;
			}
			if (sameName(item.name(), line.name())) {
				sameAmount = line;
				break;
			}
			if (sameAmount == null) {
				sameAmount = line;
			}
		}
		if (sameAmount != null) {
			lines.remove(sameAmount);
		}
		return sameAmount;
	}

	/** 띄어쓰기·대소문자를 무시하고 한쪽이 다른 쪽을 포함하면 같은 이름으로 본다 ("우유" ↔ "흰우유") */
	static boolean sameName(String expected, String actual) {
		if (expected == null || actual == null) {
			return false;
		}
		String a = normalize(expected);
		String b = normalize(actual);
		return !a.isEmpty() && !b.isEmpty() && (a.contains(b) || b.contains(a));
	}

	private static String normalize(String value) {
		return value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
	}

}
