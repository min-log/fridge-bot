package com.fridgebot.inventory;

import java.time.LocalDate;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 유통기한을 입력하지 않았을 때 구매일 + 기본 일수로 추정한다.
 * 재료 이름별 일수(item_shelf_life)가 있으면 그것을, 없으면 카테고리·보관 위치별 일수를 쓴다.
 * AI 추정이 아닌 규칙이라 결과가 항상 같고 테스트할 수 있다.
 */
@Component
@RequiredArgsConstructor
public class ShelfLifePolicy {

	private final ShelfLifeRepository repository;

	private final ItemShelfLifeRepository itemRepository;

	public LocalDate estimate(String name, ItemCategory category, StorageLocation location, LocalDate purchasedOn) {
		return purchasedOn.plusDays(days(name, category, location));
	}

	public int days(String name, ItemCategory category, StorageLocation location) {
		return itemRepository.findById(new ItemShelfLife.Key(normalize(name), location))
			.map(ItemShelfLife::getDefaultDays)
			.or(() -> repository.findById(new ShelfLife.Key(category, location)).map(ShelfLife::getDefaultDays))
			.or(() -> repository.findById(new ShelfLife.Key(ItemCategory.ETC, location)).map(ShelfLife::getDefaultDays))
			.orElseThrow(() -> new IllegalStateException("기본 보관 일수가 없습니다: " + category + "/" + location));
	}

	/** "깐 마늘"과 "깐마늘"을 같게 본다 */
	static String normalize(String name) {
		return name == null ? "" : name.replaceAll("\\s+", "");
	}

}
