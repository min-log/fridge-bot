package com.fridgebot.recipe;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import com.fridgebot.common.ApiException;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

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

	/** AI가 정리한 레시피의 참고 링크 (네이버 검색 결과). 본문은 가져오지 않는다 (ADR 0012) */
	@JdbcTypeCode(SqlTypes.JSON)
	private List<String> sourceUrls;

	@Column(nullable = false)
	private boolean hidden;

	private Long createdBy;

	/** 레시피 내용이 바뀌면 다시 임베딩한다 (PENDING → DONE / FAILED, 설계 2.6). 상태는 RecipeEmbeddingStore가 바꾼다 */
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

	/**
	 * AI가 정리한 공용 레시피. 같은 메뉴를 두 번 만들지 않게 이름(띄어쓰기 뺀 것)을 원본 번호로 쓴다
	 * (uk_recipes_source_external)
	 */
	public static Recipe generated(RecipeDraft draft, List<String> sourceUrls, Long createdBy) {
		if (!draft.problems().isEmpty()) {
			throw new IllegalArgumentException("규칙에 맞지 않는 레시피: " + draft.problems());
		}
		Recipe recipe = new Recipe();
		recipe.source = RecipeSource.GENERATED;
		String title = draft.title().strip();
		recipe.externalId = generatedKey(title);
		recipe.sourceUrls = List.copyOf(sourceUrls);
		recipe.createdBy = createdBy;
		recipe.apply(title, null, draft.cleanSteps(), draft.lines());
		return recipe;
	}

	/** AI가 정리한 레시피를 찾는 원본 번호 */
	public static String generatedKey(String menuName) {
		return RecipeNames.normalize(menuName);
	}

	/** "별로였어요": AI가 정리한 레시피만 숨긴다. 숨긴 메뉴는 다시 만들지 않고 검색 링크만 보여 준다 */
	public void report() {
		if (source != RecipeSource.GENERATED) {
			throw ApiException.conflict("RECIPE_NOT_REPORTABLE", "AI가 정리한 레시피만 신고할 수 있습니다.");
		}
		hidden = true;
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
