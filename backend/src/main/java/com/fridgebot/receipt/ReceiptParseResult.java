package com.fridgebot.receipt;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import com.fridgebot.ingredient.IngredientCatalog;
import com.fridgebot.ingredient.IngredientCatalog.Ingredient;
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

	/** 재료 목록 없이 모델 출력만으로 정리한다 (채점·단위 테스트용) */
	public List<ReceiptLine> lines() {
		return lines(IngredientCatalog.EMPTY);
	}

	/**
	 * 저장할 품목으로 정리한다.
	 * <ul>
	 * <li>이름이 없거나, 수량·금액이 0 이하인 줄(할인·환불 줄 등)은 뺀다</li>
	 * <li>모르는 단위는 개(PIECE)</li>
	 * <li>분류: 모델이 정한 분류가 없거나 기타(ETC)면, 재고 이름을 재료 목록에서 찾아 그 분류를 쓴다. 못 찾으면 기타</li>
	 * <li>재고 제외: 재료 목록에 있는 이름이면 먹는 것으로 본다. 아니면 모델의 food 값을 따르고,
	 * 모델에게 묻지 않았으면(food 없음) 봉투·세제 같은 말이 들어간 품목만 제외한다 (ADR 0024)</li>
	 * </ul>
	 */
	public List<ReceiptLine> lines(IngredientCatalog catalog) {
		if (items == null) {
			return List.of();
		}
		return items.stream().filter(Objects::nonNull).filter(ReceiptParseResult::valid).map(line -> {
			String raw = trim(line.rawName() != null && !line.rawName().isBlank() ? line.rawName() : line.name());
			String name = trim(line.name() != null && !line.name().isBlank() ? line.name() : raw);
			BigDecimal unitPrice = line.unitPrice() != null && line.unitPrice().signum() > 0 ? line.unitPrice()
					: null;
			Optional<Ingredient> known = catalog.find(name);
			ItemCategory category = category(line.category());
			if (category == ItemCategory.ETC && known.isPresent()) {
				category = known.get().category();
			}
			boolean excluded = known.isEmpty() && (line.food() != null ? !line.food()
					: IngredientCatalog.looksNonFood(raw) || IngredientCatalog.looksNonFood(name));
			return new ReceiptLine(raw, name, category, line.quantity(), unit(line.unit()), unitPrice, line.amount(),
					excluded);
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
