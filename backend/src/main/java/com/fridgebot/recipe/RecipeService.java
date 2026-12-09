package com.fridgebot.recipe;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.fridgebot.common.ApiException;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.inventory.InventoryItem;
import com.fridgebot.inventory.InventoryItemRepository;
import com.fridgebot.inventory.ItemStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 레시피 찾기·보기. 재료마다 우리 냉장고(보관 중인 재고)에 있는지 함께 돌려준다 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecipeService {

	static final int PAGE_SIZE = 20;

	private final RecipeRepository recipes;

	private final InventoryItemRepository items;

	private final HouseholdService householdService;

	/** 이름으로 찾기. 빈 검색어면 전체를 이름순으로 */
	public RecipeViews.Page search(Long userId, String query, int page) {
		Long householdId = householdService.requireHouseholdId(userId);
		String q = RecipeNames.normalize(query).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		Slice<Recipe> slice = recipes.search(householdId, q, PageRequest.of(page, PAGE_SIZE));
		List<Long> ids = slice.getContent().stream().map(Recipe::getId).toList();
		Map<Long, List<String>> names = ids.isEmpty() ? Map.of()
				: recipes.ingredientNames(ids)
					.stream()
					.collect(Collectors.groupingBy(RecipeRepository.IngredientName::getRecipeId,
							Collectors.mapping(RecipeRepository.IngredientName::getNormalizedName, Collectors.toList())));
		Set<String> owned = owned(householdId);
		List<RecipeViews.Summary> summaries = slice.getContent().stream().map(recipe -> {
			List<String> ingredientNames = names.getOrDefault(recipe.getId(), List.of());
			int ownedCount = (int) ingredientNames.stream().filter(n -> RecipeNames.isOwned(n, owned)).count();
			return new RecipeViews.Summary(recipe.getId(), recipe.getTitle(), recipe.getCategory(), recipe.getSource(),
					ingredientNames.size(), ownedCount);
		}).toList();
		return new RecipeViews.Page(summaries, slice.hasNext());
	}

	public RecipeViews.Detail get(Long userId, Long recipeId) {
		Long householdId = householdService.requireHouseholdId(userId);
		Recipe recipe = recipes.findVisible(recipeId, householdId)
			.orElseThrow(() -> ApiException.notFound("RECIPE_NOT_FOUND", "레시피를 찾을 수 없습니다."));
		Set<String> owned = owned(householdId);
		List<RecipeViews.Ingredient> ingredients = recipe.getIngredients()
			.stream()
			.map(i -> new RecipeViews.Ingredient(i.getSection(), i.getName(), i.getAmountText(), i.getRawText(),
					RecipeNames.isOwned(i.getNormalizedName(), owned)))
			.toList();
		int named = (int) ingredients.stream().filter(i -> i.name() != null).count();
		int ownedCount = (int) ingredients.stream().filter(i -> i.name() != null && i.owned()).count();
		String attribution = recipe.getSource() == RecipeSource.PUBLIC_DB ? RecipeViews.PUBLIC_DB_ATTRIBUTION : null;
		return new RecipeViews.Detail(recipe.getId(), recipe.getTitle(), recipe.getCategory(), recipe.getSource(),
				attribution, ingredients, named, ownedCount, recipe.stepList(),
				recipe.getSourceUrls() == null ? List.of() : recipe.getSourceUrls());
	}

	/** "별로였어요": AI가 정리한 레시피를 숨긴다 (공용 레시피라 모든 가구에서 숨는다) */
	@Transactional
	public void report(Long userId, Long recipeId) {
		Long householdId = householdService.requireHouseholdId(userId);
		recipes.findVisible(recipeId, householdId)
			.orElseThrow(() -> ApiException.notFound("RECIPE_NOT_FOUND", "레시피를 찾을 수 없습니다."))
			.report();
	}

	private Set<String> owned(Long householdId) {
		return RecipeNames.owned(items.search(householdId, ItemStatus.ACTIVE, null, null)
			.stream()
			.map(InventoryItem::getName)
			.toList());
	}

}
