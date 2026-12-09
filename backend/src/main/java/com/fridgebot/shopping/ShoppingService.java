package com.fridgebot.shopping;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.fridgebot.common.ApiException;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.ingredient.IngredientCatalog;
import com.fridgebot.inventory.InventoryItem;
import com.fridgebot.inventory.InventoryItemView;
import com.fridgebot.inventory.InventoryService;
import com.fridgebot.inventory.InventoryService.NewItem;
import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.inventory.StorageLocation;
import com.fridgebot.recipe.Recipe;
import com.fridgebot.recipe.RecipeRepository;
import com.fridgebot.recipe.RecipeService;
import com.fridgebot.recipe.RecipeViews;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 장보기 목록 (설계 2.9). 체크는 "샀음" 표시만 하고, "냉장고에 넣기"로 확정하면
 * 한 트랜잭션에서 재고를 만들고 목록에서 지운다 (ADR 0026)
 */
@Service
@RequiredArgsConstructor
public class ShoppingService {

	private final ShoppingItemRepository items;

	private final HouseholdService householdService;

	private final InventoryService inventoryService;

	private final RecipeService recipeService;

	private final RecipeRepository recipes;

	private final IngredientCatalog catalog;

	private final Clock clock;

	/**
	 * @param toBuy 살 것 (담은 순)
	 * @param bought 산 것으로 체크했고 아직 냉장고에 넣지 않은 것 (체크한 순)
	 */
	public record ShoppingList(List<ShoppingItemView> toBuy, List<ShoppingItemView> bought) {
	}

	/** 냉장고에 넣을 항목 (화면이 본 version과 함께) */
	public record ToStore(Long id, Long version) {
	}

	/**
	 * 냉장고에 넣은 결과. 같은 재료가 냉장고에 있으면 그 줄에 합쳐진다
	 * @param items 담긴 재고 (합쳐졌으면 합친 뒤 상태)
	 * @param added 재고 id → 이번에 늘어난 양
	 */
	public record Stored(List<InventoryItemView> items, Map<Long, BigDecimal> added) {
	}

	/**
	 * @param added 새로 담은 재료
	 * @param alreadyInList 이미 살 것으로 담겨 있어 건너뛴 재료 수
	 */
	public record AddedFromRecipe(List<ShoppingItemView> added, int alreadyInList) {
	}

	@Transactional(readOnly = true)
	public ShoppingList list(Long userId) {
		Long householdId = householdService.requireHouseholdId(userId);
		List<ShoppingItem> toBuy = items.findByHouseholdIdAndStatusOrderByIdAsc(householdId, ShoppingStatus.TODO);
		List<ShoppingItem> bought = items.findByHouseholdIdAndStatusOrderByBoughtAtAscIdAsc(householdId,
				ShoppingStatus.BOUGHT);
		Map<Long, String> titles = titles(toBuy, bought);
		return new ShoppingList(views(toBuy, titles), views(bought, titles));
	}

	/** 직접 담기. 같은 재료가 이미 살 것으로 있으면 그것을 돌려준다 */
	@Transactional
	public ShoppingItemView add(Long userId, String name, String amountText) {
		Long householdId = householdService.requireHouseholdId(userId);
		ShoppingItem item = new ShoppingItem(householdId, name, amountText, null, null, null, userId);
		ShoppingItem existing = items
			.findFirstByHouseholdIdAndNormalizedNameAndStatus(householdId, item.getNormalizedName(), ShoppingStatus.TODO)
			.orElse(null);
		if (existing != null) {
			return ShoppingItemView.of(existing, title(existing.getRecipeId()));
		}
		return ShoppingItemView.of(saveNew(item), null);
	}

	/** "없는 재료 담기": 레시피 재료 중 냉장고에 없고 아직 살 것으로 담기지 않은 것을 담는다 */
	@Transactional
	public AddedFromRecipe addFromRecipe(Long userId, Long recipeId) {
		Long householdId = householdService.requireHouseholdId(userId);
		RecipeViews.Missing missing = recipeService.missingIngredients(householdId, recipeId);
		Set<String> toBuy = new HashSet<>(items.todoNames(householdId));
		List<ShoppingItemView> added = new ArrayList<>();
		int skipped = 0;
		for (RecipeViews.MissingIngredient ingredient : missing.ingredients()) {
			ShoppingItem item = new ShoppingItem(householdId, ingredient.name(), ingredient.amountText(),
					ingredient.quantity(), ingredient.unit(), recipeId, userId);
			if (!toBuy.add(item.getNormalizedName())) {
				skipped++;
				continue;
			}
			added.add(ShoppingItemView.of(saveNew(item), missing.title()));
		}
		return new AddedFromRecipe(added, skipped);
	}

	/** 샀음으로 체크한다. 냉장고에는 아직 넣지 않는다 */
	@Transactional
	public ShoppingItemView check(Long userId, Long id, Long version) {
		ShoppingItem item = findForChange(userId, id, version);
		item.check(clock.instant());
		items.flush();
		return ShoppingItemView.of(item, title(item.getRecipeId()));
	}

	/**
	 * 체크 취소: 다시 살 것으로 둔다.
	 * 그사이 같은 재료를 살 것으로 또 담았으면 이 줄은 지우고 그 줄을 돌려준다 (같은 재료가 두 줄 되지 않게)
	 */
	@Transactional
	public ShoppingItemView uncheck(Long userId, Long id, Long version) {
		ShoppingItem item = findForChange(userId, id, version);
		// 바꾸기 전에 찾는다: 살 것으로 되돌린 뒤에 찾으면 그 변경이 먼저 반영되어 유니크 인덱스에 걸린다
		ShoppingItem other = items
			.findFirstByHouseholdIdAndNormalizedNameAndStatus(item.getHouseholdId(), item.getNormalizedName(),
					ShoppingStatus.TODO)
			.orElse(null);
		item.uncheck();
		if (other != null) {
			items.delete(item);
		}
		items.flush();
		ShoppingItem result = other != null ? other : item;
		return ShoppingItemView.of(result, title(result.getRecipeId()));
	}

	/**
	 * 산 것을 냉장고에 넣는다: 재고를 만들고(같은 재료가 있으면 합친다) 목록에서 지운다. 하나라도 실패하면 모두 되돌린다.
	 * 분류·보관 위치는 같은 이름으로 마지막에 담은 재고를 따르고, 없으면 재료 목록의 분류와 그 분류에 흔한 보관 위치.
	 * 유통기한은 기본값 규칙 (ADR 0010). 넣은 뒤 화면에서 고친다
	 */
	@Transactional
	public Stored store(Long userId, List<ToStore> requests) {
		Map<Long, InventoryItemView> byId = new LinkedHashMap<>();
		Map<Long, BigDecimal> added = new LinkedHashMap<>();
		for (ToStore request : requests) {
			ShoppingItem item = findForChange(userId, request.id(), request.version());
			item.requireBought();
			BigDecimal quantity = purchaseQuantity(item);
			InventoryItem last = inventoryService.lastWithName(item.getHouseholdId(), item.getName()).orElse(null);
			ItemCategory category = last != null ? last.getCategory()
					: catalog.find(item.getName()).map(IngredientCatalog.Ingredient::category).orElse(ItemCategory.ETC);
			StorageLocation location = last != null ? last.getLocation() : usualLocation(category);
			InventoryItemView view = inventoryService.create(userId, new NewItem(item.getName(), category, quantity,
					item.getUnit() != null ? item.getUnit() : QuantityUnit.PIECE, location, null, null));
			byId.put(view.id(), view);
			added.merge(view.id(), quantity, BigDecimal::add);
			items.delete(item);
		}
		items.flush();
		return new Stored(List.copyOf(byId.values()), added);
	}

	/** 목록에서 지운다. 산 것을 지워도 만든 재고는 그대로 둔다 */
	@Transactional
	public void delete(Long userId, Long id, Long version) {
		items.delete(findForChange(userId, id, version));
	}

	private ShoppingItem findForChange(Long userId, Long id, Long version) {
		Long householdId = householdService.requireHouseholdId(userId);
		ShoppingItem item = items.findByIdAndHouseholdId(id, householdId)
			.orElseThrow(() -> ApiException.notFound("SHOPPING_ITEM_NOT_FOUND", "장보기 항목을 찾을 수 없어요."));
		item.requireVersion(version);
		return item;
	}

	/** 두 사람이 같은 재료를 동시에 담으면 한쪽은 유니크 인덱스에 걸린다 */
	private ShoppingItem saveNew(ShoppingItem item) {
		try {
			return items.saveAndFlush(item);
		}
		catch (DataIntegrityViolationException ex) {
			throw ApiException.conflict("SHOPPING_ITEM_EXISTS", "이미 장보기 목록에 있어요.");
		}
	}

	/** 레시피 양으로 산다. 개수는 올림한다 (양파 1/6개 → 1개). 양을 모르면 1 */
	static BigDecimal purchaseQuantity(ShoppingItem item) {
		if (item.getQuantity() == null) {
			return BigDecimal.ONE;
		}
		if (item.getUnit() == QuantityUnit.PIECE || item.getUnit() == QuantityUnit.BAG
				|| item.getUnit() == QuantityUnit.PACK || item.getUnit() == QuantityUnit.BUNCH) {
			return item.getQuantity().setScale(0, RoundingMode.CEILING).max(BigDecimal.ONE);
		}
		return item.getQuantity();
	}

	static StorageLocation usualLocation(ItemCategory category) {
		return switch (category) {
			case FROZEN_FOOD -> StorageLocation.FREEZER;
			case GRAIN -> StorageLocation.PANTRY;
			default -> StorageLocation.FRIDGE;
		};
	}

	private List<ShoppingItemView> views(List<ShoppingItem> list, Map<Long, String> titles) {
		return list.stream().map(i -> ShoppingItemView.of(i, titles.get(i.getRecipeId()))).toList();
	}

	private Map<Long, String> titles(List<ShoppingItem> toBuy, List<ShoppingItem> bought) {
		List<Long> ids = Stream.concat(toBuy.stream(), bought.stream())
			.map(ShoppingItem::getRecipeId)
			.filter(Objects::nonNull)
			.distinct()
			.toList();
		return recipes.findAllById(ids).stream().collect(Collectors.toMap(Recipe::getId, Recipe::getTitle));
	}

	private String title(Long recipeId) {
		return recipeId == null ? null : recipes.findById(recipeId).map(Recipe::getTitle).orElse(null);
	}

}
