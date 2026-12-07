package com.fridgebot.recipe;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RecipeRepository extends JpaRepository<Recipe, Long> {

	Optional<Recipe> findBySourceAndExternalId(RecipeSource source, String externalId);

	/** 공용 레시피와 우리 가구 레시피. 숨긴 것은 빼고, 이름이 같은 것 → 앞이 같은 것 → 들어 있는 것 순서 */
	@Query("""
			select r from Recipe r
			where (r.householdId is null or r.householdId = :householdId) and r.hidden = false
			  and r.normalizedTitle like concat('%', :query, '%') escape '\\'
			order by case when r.normalizedTitle = :query then 0
			              when r.normalizedTitle like concat(:query, '%') escape '\\' then 1 else 2 end,
			         r.title, r.id""")
	Slice<Recipe> search(Long householdId, String query, Pageable pageable);

	@Query("""
			select r from Recipe r
			where r.id = :id and (r.householdId is null or r.householdId = :householdId) and r.hidden = false""")
	Optional<Recipe> findVisible(Long id, Long householdId);

	/** 목록 화면의 "N개 중 M개 있음"용: 레시피별 이름을 나눈 재료 */
	@Query("""
			select i.recipe.id as recipeId, i.normalizedName as normalizedName from RecipeIngredient i
			where i.recipe.id in :recipeIds and i.normalizedName is not null""")
	List<IngredientName> ingredientNames(Collection<Long> recipeIds);

	interface IngredientName {

		Long getRecipeId();

		String getNormalizedName();

	}

}
