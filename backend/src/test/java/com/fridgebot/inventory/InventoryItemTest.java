package com.fridgebot.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.fridgebot.common.ApiException;
import com.fridgebot.inventory.InventoryItem.Changes;
import org.junit.jupiter.api.Test;

class InventoryItemTest {

	static final LocalDate BOUGHT = LocalDate.of(2026, 12, 1);

	static final Long USER = 1L;

	InventoryItem eggs(LocalDate expiresOn) {
		return new InventoryItem(10L, "계란", ItemCategory.EGG, new BigDecimal("10"), QuantityUnit.PIECE,
				StorageLocation.FRIDGE, BOUGHT, expiresOn, BOUGHT.plusDays(21));
	}

	@Test
	void usesEnteredExpiryOrFallsBackToEstimate() {
		InventoryItem entered = eggs(LocalDate.of(2026, 12, 10));
		assertThat(entered.getExpiresOn()).isEqualTo(LocalDate.of(2026, 12, 10));
		assertThat(entered.isExpiresOnEstimated()).isFalse();

		InventoryItem estimated = eggs(null);
		assertThat(estimated.getExpiresOn()).isEqualTo(BOUGHT.plusDays(21));
		assertThat(estimated.isExpiresOnEstimated()).isTrue();
	}

	@Test
	void addMoreIncreasesQuantityAndEnteredDateClearsEstimate() {
		InventoryItem item = eggs(null);

		InventoryEvent event = item.addMore(USER, new BigDecimal("6"), false);
		assertThat(item.getQuantity()).isEqualByComparingTo("16");
		assertThat(event.getType()).isEqualTo(InventoryEventType.ADD);
		assertThat(event.getQuantityDelta()).isEqualByComparingTo("6");
		assertThat(item.isExpiresOnEstimated()).isTrue();

		item.addMore(USER, BigDecimal.ONE, true);
		assertThat(item.isExpiresOnEstimated()).isFalse();
		assertThatThrownBy(() -> item.addMore(USER, BigDecimal.ZERO, false)).isInstanceOf(ApiException.class);
	}

	@Test
	void partialConsumeKeepsItemActive() {
		InventoryItem item = eggs(null);

		InventoryEvent event = item.consume(USER, new BigDecimal("3"));

		assertThat(item.getQuantity()).isEqualByComparingTo("7");
		assertThat(item.getStatus()).isEqualTo(ItemStatus.ACTIVE);
		assertThat(event.getType()).isEqualTo(InventoryEventType.CONSUME);
		assertThat(event.getQuantityDelta()).isEqualByComparingTo("-3");
	}

	@Test
	void consumingEverythingMarksConsumed() {
		InventoryItem item = eggs(null);

		item.consume(USER, new BigDecimal("10"));

		assertThat(item.getQuantity()).isEqualByComparingTo("0");
		assertThat(item.getStatus()).isEqualTo(ItemStatus.CONSUMED);
	}

	@Test
	void cannotConsumeMoreThanLeft() {
		InventoryItem item = eggs(null);

		assertThatThrownBy(() -> item.consume(USER, new BigDecimal("10.01")))
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("INSUFFICIENT_QUANTITY"));
		assertThatThrownBy(() -> item.consume(USER, BigDecimal.ZERO))
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("INVALID_QUANTITY"));
	}

	@Test
	void discardRemovesRemainingQuantityWithReason() {
		InventoryItem item = eggs(null);
		item.consume(USER, new BigDecimal("4"));

		InventoryEvent event = item.discard(USER, DiscardReason.EXPIRED);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.DISCARDED);
		assertThat(event.getQuantityDelta()).isEqualByComparingTo("-6");
		assertThat(event.getReason()).isEqualTo(DiscardReason.EXPIRED);
	}

	@Test
	void finishedItemCannotBeUsedOrDiscardedAgain() {
		InventoryItem item = eggs(null);
		item.discard(USER, DiscardReason.SPOILED);

		assertThatThrownBy(() -> item.consume(USER, BigDecimal.ONE))
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("ITEM_NOT_ACTIVE"));
		assertThatThrownBy(() -> item.discard(USER, DiscardReason.OTHER)).isInstanceOf(ApiException.class);
	}

	@Test
	void deleteIsSeparateFromDiscard() {
		InventoryItem item = eggs(null);

		InventoryEvent event = item.delete(USER);

		assertThat(item.getStatus()).isEqualTo(ItemStatus.DELETED);
		assertThat(event.getType()).isEqualTo(InventoryEventType.DELETE);
		assertThat(event.getReason()).isNull();
		assertThatThrownBy(() -> item.delete(USER)).isInstanceOf(ApiException.class);
	}

	@Test
	void finishedItemCanStillBeDeletedWithoutQuantityChange() {
		InventoryItem item = eggs(null);
		item.consume(USER, new BigDecimal("10"));

		assertThat(item.delete(USER).getQuantityDelta()).isEqualByComparingTo("0");
	}

	@Test
	void updateRecordsQuantityAdjustment() {
		InventoryItem item = eggs(null);

		InventoryEvent event = item.update(USER, new Changes("유정란", null, new BigDecimal("12"), null, null, null), null);

		assertThat(item.getName()).isEqualTo("유정란");
		assertThat(event.getType()).isEqualTo(InventoryEventType.ADJUST);
		assertThat(event.getQuantityDelta()).isEqualByComparingTo("2");
		assertThat(item.update(USER, new Changes("유정란", null, null, null, null, null), null)).isNull();
	}

	@Test
	void movingEstimatedItemReestimatesExpiry() {
		InventoryItem item = eggs(null);
		Changes toFreezer = new Changes(null, null, null, null, StorageLocation.FREEZER, null);

		assertThat(item.needsReestimate(toFreezer)).isTrue();
		item.update(USER, toFreezer, BOUGHT.plusDays(30));

		assertThat(item.getExpiresOn()).isEqualTo(BOUGHT.plusDays(30));
		assertThat(item.isExpiresOnEstimated()).isTrue();
	}

	@Test
	void renamingEstimatedItemReestimatesButSameNameDoesNot() {
		InventoryItem item = eggs(null);

		assertThat(item.needsReestimate(new Changes("메추리알", null, null, null, null, null))).isTrue();
		assertThat(item.needsReestimate(new Changes(" " + item.getName() + " ", null, null, null, null, null))).isFalse();
	}

	@Test
	void enteredExpiryIsNeverOverwrittenByEstimate() {
		InventoryItem item = eggs(LocalDate.of(2026, 12, 10));
		Changes toFreezer = new Changes(null, null, null, null, StorageLocation.FREEZER, null);

		assertThat(item.needsReestimate(toFreezer)).isFalse();
	}

}
