package com.fridgebot.recipe;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SavedRecipeRepository extends JpaRepository<SavedRecipe, SavedRecipe.Key> {

	/** 찜한 순서(최근 먼저). 숨긴 레시피는 빼고 보여 준다 */
	@Query("""
			select r from SavedRecipe s join Recipe r on r.id = s.id.recipeId
			where s.id.householdId = :householdId and r.hidden = false
			order by s.createdAt desc, r.id desc""")
	Slice<Recipe> findRecipes(Long householdId, Pageable pageable);

}
