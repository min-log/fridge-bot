package com.fridgebot.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;

import com.fridgebot.common.ApiException;
import com.fridgebot.inventory.QuantityUnit;
import org.junit.jupiter.api.Test;

class ShoppingItemTest {

	@Test
	void normalizesTheNameAndDropsAnAmountItCannotBuyBy() {
		ShoppingItem egg = new ShoppingItem(1L, " 달걀 ", "2개", new BigDecimal("2"), QuantityUnit.PIECE, null, 1L);
		assertThat(egg.getName()).isEqualTo("달걀");
		assertThat(egg.getNormalizedName()).isEqualTo(ShoppingItem.key("계란"));

		ShoppingItem salt = new ShoppingItem(1L, "소금", "약간", BigDecimal.ZERO, QuantityUnit.G, null, 1L);
		assertThat(salt.getQuantity()).isNull();
		assertThat(salt.getUnit()).isNull();

		assertThatThrownBy(() -> new ShoppingItem(1L, "  ", null, null, null, null, 1L))
			.isInstanceOf(ApiException.class);
	}

	@Test
	void checkingOnlyMarksItBoughtAndOnlyBoughtItemsCanBeStored() {
		ShoppingItem item = new ShoppingItem(1L, "우유", null, null, null, null, 1L);
		assertThatThrownBy(item::requireBought).isInstanceOf(ApiException.class);

		item.check(Instant.EPOCH);
		assertThat(item.getStatus()).isEqualTo(ShoppingStatus.BOUGHT);
		assertThat(item.getBoughtAt()).isEqualTo(Instant.EPOCH);
		item.requireBought();
		assertThatThrownBy(() -> item.check(Instant.EPOCH)).isInstanceOf(ApiException.class);

		item.uncheck();
		assertThat(item.getStatus()).isEqualTo(ShoppingStatus.TODO);
		assertThat(item.getBoughtAt()).isNull();
		assertThatThrownBy(item::uncheck).isInstanceOf(ApiException.class);
	}

	@Test
	void buysWholePiecesButKeepsWeights() {
		assertThat(ShoppingService.purchaseQuantity(
				new ShoppingItem(1L, "양파", "1/6개", new BigDecimal("0.17"), QuantityUnit.PIECE, null, 1L)))
			.isEqualByComparingTo("1");
		assertThat(ShoppingService.purchaseQuantity(
				new ShoppingItem(1L, "돼지고기", "200g", new BigDecimal("200"), QuantityUnit.G, null, 1L)))
			.isEqualByComparingTo("200");
		assertThat(ShoppingService.purchaseQuantity(new ShoppingItem(1L, "소금", "약간", null, null, null, 1L)))
			.isEqualByComparingTo("1");
	}

}
