package com.fridgebot.recipe;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.fridgebot.common.ApiException;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.inventory.InventoryItem;
import com.fridgebot.inventory.InventoryItemRepository;
import com.fridgebot.inventory.ItemStatus;
import com.fridgebot.shopping.ShoppingItem;
import com.fridgebot.shopping.ShoppingItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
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

	private final SavedRecipeRepository savedRecipes;

	private final ShoppingItemRepository shoppingItems;

	/** 이름으로 찾기. 빈 검색어면 전체를 이름순으로 */
	public RecipeViews.Page search(Long userId, String query, int page) {
		Long householdId = householdService.requireHouseholdId(userId);
		String q = RecipeNames.normalize(query).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		return page(householdId, recipes.search(householdId, q, PageRequest.of(page, PAGE_SIZE)));
	}

	/** 우리 가구가 찜한 레시피 (최근 찜한 것 먼저, 20개씩) */
	public RecipeViews.Page saved(Long userId, int page) {
		Long householdId = householdService.requireHouseholdId(userId);
		return page(householdId, savedRecipes.findRecipes(householdId, PageRequest.of(page, PAGE_SIZE)));
	}

	/** 찜하기. 이미 찜했으면 그대로 */
	@Transactional
	public void save(Long userId, Long recipeId) {
		Long householdId = householdService.requireHouseholdId(userId);
		visible(recipeId, householdId);
		SavedRecipe.Key key = new SavedRecipe.Key(householdId, recipeId);
		if (!savedRecipes.existsById(key)) {
			savedRecipes.save(new SavedRecipe(householdId, recipeId, userId));
		}
	}

	/** 찜 취소. 찜하지 않았으면 그대로 */
	@Transactional
	public void unsave(Long userId, Long recipeId) {
		Long householdId = householdService.requireHouseholdId(userId);
		savedRecipes.deleteById(new SavedRecipe.Key(householdId, recipeId));
	}

	public RecipeViews.Detail get(Long userId, Long recipeId) {
		Long householdId = householdService.requireHouseholdId(userId);
		Recipe recipe = visible(recipeId, householdId);
		Set<String> owned = owned(householdId);
		Set<String> toBuy = Set.copyOf(shoppingItems.todoNames(householdId));
		List<RecipeViews.Ingredient> ingredients = recipe.getIngredients()
			.stream()
			.map(i -> new RecipeViews.Ingredient(i.getSection(), i.getName(), i.getAmountText(), i.getRawText(),
					RecipeNames.isOwned(i.getNormalizedName(), owned),
					i.getName() != null && toBuy.contains(ShoppingItem.key(i.getName()))))
			.toList();
		int named = (int) ingredients.stream().filter(i -> i.name() != null).count();
		int ownedCount = (int) ingredients.stream().filter(i -> i.name() != null && i.owned()).count();
		String attribution = recipe.getSource() == RecipeSource.PUBLIC_DB ? RecipeViews.PUBLIC_DB_ATTRIBUTION : null;
		return new RecipeViews.Detail(recipe.getId(), recipe.getTitle(), recipe.getCategory(), recipe.getSource(),
				attribution, ingredients, named, ownedCount, recipe.stepList(),
				recipe.getSourceUrls() == null ? List.of() : recipe.getSourceUrls(),
				savedRecipes.existsById(new SavedRecipe.Key(householdId, recipeId)));
	}

	/**
	 * 장보기에 담을 재료: 이름을 나눈 줄 중 냉장고에 없는 것. 같은 재료가 두 번 나오면 한 번만.
	 * 호출하는 쪽의 트랜잭션 안에서 부른다 (재료는 지연 로딩)
	 */
	public RecipeViews.Missing missingIngredients(Long householdId, Long recipeId) {
		Recipe recipe = visible(recipeId, householdId);
		Set<String> owned = owned(householdId);
		Map<String, RecipeViews.MissingIngredient> byKey = new LinkedHashMap<>();
		recipe.getIngredients()
			.stream()
			.filter(i -> i.getName() != null && !RecipeNames.isOwned(i.getNormalizedName(), owned))
			.forEach(i -> byKey.putIfAbsent(ShoppingItem.key(i.getName()), new RecipeViews.MissingIngredient(i.getName(),
					i.getAmountText(), i.getQuantity(), i.getUnit())));
		return new RecipeViews.Missing(recipe.getId(), recipe.getTitle(), List.copyOf(byKey.values()));
	}

	/** "별로였어요": AI가 정리한 레시피를 숨긴다 (공용 레시피라 모든 가구에서 숨는다) */
	@Transactional
	public void report(Long userId, Long recipeId) {
		Long householdId = householdService.requireHouseholdId(userId);
		recipes.findVisible(recipeId, householdId)
			.orElseThrow(() -> ApiException.notFound("RECIPE_NOT_FOUND", "레시피를 찾을 수 없습니다."))
			.report();
	}

	private Recipe visible(Long recipeId, Long householdId) {
		return recipes.findVisible(recipeId, householdId)
			.orElseThrow(() -> ApiException.notFound("RECIPE_NOT_FOUND", "레시피를 찾을 수 없습니다."));
	}

	/**
	 * 이 재료들(같은 말 포함)이 들어간 레시피 (대화에서 "바나나로 뭐 만들어?")
	 */
	public List<RecipeViews.Summary> usingIngredients(Long householdId, Collection<String> names, int limit) {
		Set<String> query = RecipeNames.withSynonyms(names.stream()
			.map(RecipeNames::canonical)
			.filter(n -> !n.isEmpty())
			.collect(Collectors.toSet()));
		if (query.isEmpty()) {
			return List.of();
		}
		List<Long> ids = recipes.findUsingIngredients(householdId, query, limit * 3);
		if (ids.isEmpty()) {
			return List.of();
		}
		Map<Long, Recipe> byId = recipes.findAllById(ids)
			.stream()
			.collect(Collectors.toMap(Recipe::getId, r -> r));
		List<RecipeViews.Summary> found = page(householdId,
				new SliceImpl<>(ids.stream().map(byId::get).toList())).items();
		// 찾는 재료가 많이 든 상위 limit*3개 안에서, 냉장고에 있는 재료가 많은 것(바로 만들기 쉬운 것) 먼저
		return found.stream()
			.sorted(Comparator.comparingInt(RecipeViews.Summary::ownedCount)
				.reversed()
				.thenComparing(r -> ids.indexOf(r.id())))
			.limit(limit)
			.toList();
	}

	/** 목록 한 쪽: 레시피마다 재료 중 몇 개가 냉장고에 있는지 함께 */
	private RecipeViews.Page page(Long householdId, Slice<Recipe> slice) {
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

	private Set<String> owned(Long householdId) {
		return RecipeNames.owned(items.search(householdId, ItemStatus.ACTIVE, null, null)
			.stream()
			.map(InventoryItem::getName)
			.toList());
	}

}
