package com.fridgebot.receipt;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;

/**
 * 영수증 인식 모델이 돌려주는 구조화 출력 그대로의 모양 (JSON 스키마는 {@link ReceiptRecognizer}).
 * 모델 출력은 믿지 않고 {@link #lines(LocalDate)} 등에서 정리한다.
 */
public record ReceiptParseResult(String storeName, String purchasedOn, BigDecimal totalAmount, List<Line> items) {

	static final int NAME_MAX = 100;

	public record Line(String rawName, String name, String category, BigDecimal quantity, String unit,
			BigDecimal unitPrice, BigDecimal amount, Boolean food) {
	}

	/**
	 * 저장할 품목으로 정리한다.
	 * <ul>
	 * <li>이름이 없거나, 수량·금액이 0 이하인 줄(할인·환불 줄 등)은 뺀다</li>
	 * <li>모르는 카테고리는 기타(ETC), 모르는 단위는 개(PIECE)</li>
	 * <li>먹는 것이 아니면(food=false) 재고 제외로 표시한다</li>
	 * </ul>
	 */
	public List<ReceiptLine> lines() {
		if (items == null) {
			return List.of();
		}
		return items.stream().filter(Objects::nonNull).filter(ReceiptParseResult::valid).map(line -> {
			String raw = trim(line.rawName() != null && !line.rawName().isBlank() ? line.rawName() : line.name());
			String name = trim(line.name() != null && !line.name().isBlank() ? line.name() : raw);
			BigDecimal unitPrice = line.unitPrice() != null && line.unitPrice().signum() > 0 ? line.unitPrice()
					: null;
			return new ReceiptLine(raw, name, category(line.category()), line.quantity(), unit(line.unit()),
					unitPrice, line.amount(), Boolean.FALSE.equals(line.food()));
		}).toList();
	}

	/** 날짜 형식이 아니거나 오늘 이후면 버린다 (영수증 날짜를 잘못 읽은 경우) */
	public LocalDate purchasedOn(LocalDate today) {
		if (purchasedOn == null || purchasedOn.isBlank()) {
			return null;
		}
		try {
			LocalDate date = LocalDate.parse(purchasedOn.strip());
			return date.isAfter(today) ? null : date;
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

	public BigDecimal total() {
		return totalAmount != null && totalAmount.signum() >= 0 ? totalAmount : null;
	}

	public String store() {
		return storeName == null || storeName.isBlank() ? null : trim(storeName);
	}

	private static boolean valid(Line line) {
		boolean named = (line.name() != null && !line.name().isBlank())
				|| (line.rawName() != null && !line.rawName().isBlank());
		return named && line.quantity() != null && line.quantity().signum() > 0 && line.amount() != null
				&& line.amount().signum() > 0;
	}

	static ItemCategory category(String value) {
		return parse(ItemCategory.class, value, ItemCategory.ETC);
	}

	static QuantityUnit unit(String value) {
		return parse(QuantityUnit.class, value, QuantityUnit.PIECE);
	}

	private static <E extends Enum<E>> E parse(Class<E> type, String value, E fallback) {
		if (value == null) {
			return fallback;
		}
		try {
			return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException ex) {
			return fallback;
		}
	}

	private static String trim(String value) {
		String stripped = value.strip();
		return stripped.length() > NAME_MAX ? stripped.substring(0, NAME_MAX) : stripped;
	}

}
