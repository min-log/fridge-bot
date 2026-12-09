package com.fridgebot.recipe;

import java.util.List;
import java.util.StringJoiner;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 레시피 임베딩 저장·검색 (pgvector, 설계 2.6). 벡터는 JPA로 다루기 번거로워 SQL로 쓴다.
 * 검색은 같은 모델로 만든 벡터끼리만 비교한다
 */
@Component
@RequiredArgsConstructor
public class RecipeEmbeddingStore {

	/** 이만큼 실패하면 FAILED로 두고 다시 시도하지 않는다 (앱을 다시 켜면 다시 시도) */
	static final int MAX_FAILURES = 3;

	private final JdbcClient jdbc;

	/** 임베딩할 레시피 한 개: 제목·분류·재료로 만든 글 */
	public record Pending(Long recipeId, String text) {
	}

	/** 비슷한 레시피 한 개. similarity는 코사인 유사도 (1에 가까울수록 비슷) */
	public record Similar(Long recipeId, double similarity) {
	}

	/** 지금 모델로 만든 벡터가 없는 레시피를 다시 기다리게 한다 (모델을 바꿨거나 앞서 실패한 것) */
	@Transactional
	public int resetMissing(String model) {
		return jdbc.sql("""
				UPDATE recipes r SET embedding_status = 'PENDING', embedding_failures = 0
				WHERE NOT r.hidden AND (r.embedding_status <> 'PENDING' OR r.embedding_failures > 0)
				  AND NOT EXISTS (SELECT 1 FROM recipe_embeddings e WHERE e.recipe_id = r.id AND e.model = :model)
				""").param("model", model).update();
	}

	@Transactional(readOnly = true)
	public List<Pending> pending(int limit) {
		return jdbc.sql("""
				SELECT r.id, r.title, r.category,
				       string_agg(i.name, ', ' ORDER BY i.position) FILTER (WHERE i.name IS NOT NULL) AS ingredients
				FROM recipes r LEFT JOIN recipe_ingredients i ON i.recipe_id = r.id
				WHERE r.embedding_status = 'PENDING' AND NOT r.hidden
				GROUP BY r.id ORDER BY r.id LIMIT :limit
				""")
			.param("limit", limit)
			.query((rs, n) -> new Pending(rs.getLong("id"),
					text(rs.getString("title"), rs.getString("category"), rs.getString("ingredients"))))
			.list();
	}

	/** 레시피 하나 = 글 하나. 재료 이름이 추천 검색의 중심이라 재료를 꼭 넣는다 */
	static String text(String title, String category, String ingredients) {
		StringBuilder text = new StringBuilder(title);
		if (category != null && !category.isBlank()) {
			text.append(" (").append(category).append(')');
		}
		if (ingredients != null && !ingredients.isBlank()) {
			text.append(". 재료: ").append(ingredients);
		}
		return text.toString();
	}

	@Transactional
	public void save(Long recipeId, String model, float[] vector) {
		jdbc.sql("""
				INSERT INTO recipe_embeddings (recipe_id, model, embedding) VALUES (:id, :model, CAST(:v AS vector))
				ON CONFLICT (recipe_id) DO UPDATE SET model = EXCLUDED.model, embedding = EXCLUDED.embedding,
				    created_at = now()
				""").param("id", recipeId).param("model", model).param("v", literal(vector)).update();
		jdbc.sql("UPDATE recipes SET embedding_status = 'DONE', embedding_failures = 0 WHERE id = :id")
			.param("id", recipeId)
			.update();
	}

	/** 실패를 센다. MAX_FAILURES번째면 FAILED */
	@Transactional
	public void failed(List<Long> recipeIds) {
		if (recipeIds.isEmpty()) {
			return;
		}
		jdbc.sql("""
				UPDATE recipes SET embedding_failures = embedding_failures + 1,
				    embedding_status = CASE WHEN embedding_failures + 1 >= :max THEN 'FAILED' ELSE embedding_status END
				WHERE id IN (:ids)
				""").param("max", MAX_FAILURES).param("ids", recipeIds).update();
	}

	/** 우리 가구가 볼 수 있는(공용이거나 우리 가구 것, 숨기지 않은) 레시피 중 가장 비슷한 것부터 */
	@Transactional(readOnly = true)
	public List<Similar> search(Long householdId, String model, float[] query, int limit) {
		return jdbc.sql("""
				SELECT r.id, 1 - (e.embedding <=> CAST(:q AS vector)) AS similarity
				FROM recipe_embeddings e JOIN recipes r ON r.id = e.recipe_id
				WHERE e.model = :model AND NOT r.hidden AND (r.household_id IS NULL OR r.household_id = :householdId)
				ORDER BY e.embedding <=> CAST(:q AS vector) LIMIT :limit
				""")
			.param("q", literal(query))
			.param("model", model)
			.param("householdId", householdId)
			.param("limit", limit)
			.query((rs, n) -> new Similar(rs.getLong("id"), rs.getDouble("similarity")))
			.list();
	}

	static String literal(float[] vector) {
		StringJoiner joiner = new StringJoiner(",", "[", "]");
		for (float v : vector) {
			joiner.add(Float.toString(v));
		}
		return joiner.toString();
	}

}
