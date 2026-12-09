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
	void buyingLinksTheFridgeItemAndUndoingGivesItBack() {
		ShoppingItem item = new ShoppingItem(1L, "우유", null, null, null, null, 1L);
		item.bought(10L, Instant.EPOCH);
		assertThat(item.getStatus()).isEqualTo(ShoppingStatus.BOUGHT);
		assertThatThrownBy(() -> item.bought(11L, Instant.EPOCH)).isInstanceOf(ApiException.class);

		assertThat(item.unbought()).isEqualTo(10L);
		assertThat(item.getStatus()).isEqualTo(ShoppingStatus.TODO);
		assertThat(item.getInventoryItemId()).isNull();
		assertThatThrownBy(item::unbought).isInstanceOf(ApiException.class);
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
