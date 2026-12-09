package com.fridgebot.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.support.IntegrationTestSupport;
import com.fridgebot.support.StubEmbeddingModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 기다리는 레시피를 임베딩해 pgvector에 넣고, 실패는 세다가 3번째에 멈춘다 (설계 2.6) */
class RecipeEmbeddingJobTest extends IntegrationTestSupport {

	@Autowired
	RecipeEmbeddingJob job;

	@Autowired
	RecipeEmbeddingStore store;

	@Autowired
	RecipeRepository recipes;

	@Autowired
	StubEmbeddingModel embedding;

	@Autowired
	JdbcClient jdbc;

	String tag;

	@BeforeEach
	void setUp() {
		embedding.reset();
		// 다른 테스트가 남긴 기다리는 레시피를 먼저 비운다
		job.embedPending();
		embedding.reset();
		tag = UUID.randomUUID().toString().substring(0, 8);
	}

	@Test
	void embedsTitleCategoryAndIngredientsAndFindsTheClosestRecipe() {
		Long tofu = save("두부조림" + tag, "두부" + tag, "간장");
		Long salmon = save("연어구이" + tag, "연어" + tag);

		assertThat(job.embedPending()).isEqualTo(2);

		assertThat(embedding.texts()).contains("두부조림" + tag + " (반찬). 재료: 두부" + tag + ", 간장");
		assertThat(status(tofu)).isEqualTo("DONE");
		float[] query = embedding.embed("재료: 두부" + tag);
		List<RecipeEmbeddingStore.Similar> found = store.search(null, "bge-m3", query, 5);
		assertThat(found.getFirst().recipeId()).isEqualTo(tofu);
		assertThat(found).extracting(RecipeEmbeddingStore.Similar::recipeId).doesNotContainSequence(salmon, tofu);
		// 다시 돌려도 할 일이 없다
		assertThat(job.embedPending()).isZero();
	}

	@Test
	void stopsRetryingAfterThreeFailures() {
		Long id = save("실패" + tag, "무" + tag);
		embedding.fail(true);

		job.embedPending();
		job.embedPending();
		assertThat(status(id)).isEqualTo("PENDING");
		job.embedPending();

		assertThat(status(id)).isEqualTo("FAILED");
		assertThat(job.embedPending()).isZero();

		// 앱을 다시 켜면(지금 모델의 벡터가 없는 것을) 다시 시도한다
		embedding.fail(false);
		job.resetForCurrentModel();
		job.embedPending();
		assertThat(status(id)).isEqualTo("DONE");
	}

	private Long save(String title, String... ingredients) {
		List<IngredientLine> lines = java.util.Arrays.stream(ingredients)
			.map(n -> new IngredientLine(null, n + " 1개", n, "1개", BigDecimal.ONE, QuantityUnit.PIECE))
			.toList();
		return recipes.save(Recipe.fromPublicDb("emb-" + title, title, "반찬", List.of("만든다."), lines)).getId();
	}

	private String status(Long id) {
		return jdbc.sql("select embedding_status from recipes where id = :id").param("id", id).query(String.class).single();
	}

}
