package com.fridgebot.inventory;

import java.math.BigDecimal;
import java.time.Instant;

public record InventoryEventView(Long id, Long userId, String nickname, InventoryEventType type,
		BigDecimal quantityDelta, DiscardReason reason, Instant createdAt) {
}
