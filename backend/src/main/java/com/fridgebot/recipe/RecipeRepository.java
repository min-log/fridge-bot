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

	/**
	 * 메뉴 이름에 맞는 레시피 하나 (설계 2.8). 이름이 같은 것 → 한쪽이 다른 쪽을 품은 것(길이가 가까운 순)
	 * → pg_trgm 유사도가 높은 것. 한 글자 이름은 품는 것으로 맞추지 않는다
	 */
	@Query(value = """
			select r.id from recipes r
			where (r.household_id is null or r.household_id = :householdId) and r.hidden = false
			  and (r.normalized_title = :name
			       or (char_length(r.normalized_title) >= 2
			           and (strpos(r.normalized_title, :name) > 0 or strpos(:name, r.normalized_title) > 0))
			       or similarity(r.normalized_title, :name) >= :threshold)
			order by (r.normalized_title = :name) desc,
			         (strpos(r.normalized_title, :name) > 0 or strpos(:name, r.normalized_title) > 0) desc,
			         abs(char_length(r.normalized_title) - char_length(:name)),
			         similarity(r.normalized_title, :name) desc, r.id
			limit 1""", nativeQuery = true)
	Optional<Long> findClosestTitle(Long householdId, String name, double threshold);

	/**
	 * 글 안에 이름이 그대로 들어 있는 레시피 (띄어쓰기 뺀 글). 긴 이름부터.
	 * 메뉴 찾기에서 AI가 메뉴를 고르지 못했을 때 검색 결과에서 요리를 찾는 데 쓴다. 두 글자 이하 이름은 쓰지 않는다
	 */
	@Query(value = """
			select r.title from recipes r
			where (r.household_id is null or r.household_id = :householdId) and r.hidden = false
			  and char_length(r.normalized_title) >= 3 and strpos(:text, r.normalized_title) > 0
			order by char_length(r.normalized_title) desc, r.id
			limit :limit""", nativeQuery = true)
	List<String> findTitlesIn(Long householdId, String text, int limit);

	/** 가진 재료(이름 그대로)가 많이 들어간 레시피부터. 메뉴 추천의 후보를 찾는다 (임베딩이 없을 때도 쓴다) */
	@Query(value = """
			select r.id from recipes r join recipe_ingredients i on i.recipe_id = r.id
			where (r.household_id is null or r.household_id = :householdId) and r.hidden = false
			  and i.normalized_name in (:names)
			group by r.id
			order by count(distinct i.normalized_name) desc, r.id
			limit :limit""", nativeQuery = true)
	List<Long> findUsingIngredients(Long householdId, Collection<String> names, int limit);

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
