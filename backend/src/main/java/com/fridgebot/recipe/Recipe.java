package com.fridgebot.recipe;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** 레시피 하나. householdId가 없으면 모든 가구가 보는 공용 레시피다 */
@Entity
@Table(name = "recipes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Recipe {

	/** 조리 단계는 한 줄에 하나씩 저장한다 */
	static final String STEP_SEPARATOR = "\n";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private Long householdId;

	@Column(nullable = false)
	private String title;

	@Column(nullable = false)
	private String normalizedTitle;

	private String category;

	@Column(nullable = false)
	private String steps;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private RecipeSource source;

	private String externalId;

	@Column(nullable = false)
	private boolean hidden;

	/** 레시피 내용이 바뀌면 다시 임베딩한다 (11주차 추천) */
	@Column(nullable = false)
	private String embeddingStatus = "PENDING";

	@OneToMany(mappedBy = "recipe", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("position")
	private List<RecipeIngredient> ingredients = new ArrayList<>();

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;

	/** 공공 레시피 DB에서 가져온 공용 레시피 */
	public static Recipe fromPublicDb(String externalId, String title, String category, List<String> steps,
			List<IngredientLine> lines) {
		Recipe recipe = new Recipe();
		recipe.source = RecipeSource.PUBLIC_DB;
		recipe.externalId = externalId;
		recipe.apply(title, category, steps, lines);
		return recipe;
	}

	/** 다시 적재할 때 원본이 바뀌었으면 고친다. 바뀐 것이 있으면 true */
	public boolean refresh(String title, String category, List<String> steps, List<IngredientLine> lines) {
		boolean changed = !Objects.equals(this.title, title) || !Objects.equals(this.category, category)
				|| !Objects.equals(this.steps, String.join(STEP_SEPARATOR, steps)) || !sameIngredients(lines);
		if (changed) {
			apply(title, category, steps, lines);
			embeddingStatus = "PENDING";
		}
		return changed;
	}

	public List<String> stepList() {
		return steps.isEmpty() ? List.of() : Arrays.asList(steps.split(STEP_SEPARATOR));
	}

	private void apply(String title, String category, List<String> steps, List<IngredientLine> lines) {
		this.title = title;
		this.normalizedTitle = RecipeNames.normalize(title);
		this.category = category;
		this.steps = String.join(STEP_SEPARATOR, steps);
		ingredients.clear();
		for (int i = 0; i < lines.size(); i++) {
			ingredients.add(new RecipeIngredient(this, i, lines.get(i)));
		}
	}

	private boolean sameIngredients(List<IngredientLine> lines) {
		return ingredients.stream().map(RecipeIngredient::toLine).toList().equals(lines);
	}

}
