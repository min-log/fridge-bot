package com.fridgebot.inventory;

import java.time.LocalDate;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 유통기한을 입력하지 않았을 때 구매일 + 기본 일수로 추정한다.
 * AI 추정이 아닌 규칙이라 결과가 항상 같고 테스트할 수 있다.
 */
@Component
@RequiredArgsConstructor
public class ShelfLifePolicy {

	private final ShelfLifeRepository repository;

	public LocalDate estimate(ItemCategory category, StorageLocation location, LocalDate purchasedOn) {
		int days = repository.findById(new ShelfLife.Key(category, location))
			.or(() -> repository.findById(new ShelfLife.Key(ItemCategory.ETC, location)))
			.map(ShelfLife::getDefaultDays)
			.orElseThrow(() -> new IllegalStateException("기본 보관 일수가 없습니다: " + category + "/" + location));
		return purchasedOn.plusDays(days);
	}

}
