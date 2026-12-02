package com.fridgebot.receipt;

import java.math.BigDecimal;

import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;

/** 영수증 품목 한 줄의 값. AI 결과를 정리한 값이거나 사용자가 고친 값 */
public record ReceiptLine(String rawName, String name, ItemCategory category, BigDecimal quantity, QuantityUnit unit,
		BigDecimal unitPrice, BigDecimal amount, boolean excluded) {
}
