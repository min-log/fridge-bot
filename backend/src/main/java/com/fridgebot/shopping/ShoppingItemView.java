package com.fridgebot.shopping;

/**
 * 장보기 항목 응답
 * @param recipeTitle 레시피에서 담았으면 그 레시피 이름 (레시피가 지워졌거나 직접 담았으면 null)
 * @param inventoryItemId 샀음으로 체크해 만든 재고
 */
public record ShoppingItemView(Long id, String name, String amountText, Long recipeId, String recipeTitle,
		ShoppingStatus status, Long inventoryItemId, Long version) {

	static ShoppingItemView of(ShoppingItem item, String recipeTitle) {
		return new ShoppingItemView(item.getId(), item.getName(), item.getAmountText(), item.getRecipeId(), recipeTitle,
				item.getStatus(), item.getInventoryItemId(), item.getVersion());
	}

}
