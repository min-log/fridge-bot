package com.fridgebot.recipe;

import java.util.List;

import com.fridgebot.ai.AiCallException;
import com.fridgebot.ai.AiFeature;
import com.fridgebot.ai.AiGateway;
import com.fridgebot.ai.AiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 기다리는(PENDING) 레시피를 묶음으로 임베딩한다 (설계 2.6). 임베딩을 껐으면 아무것도 하지 않는다.
 * 공공 레시피를 적재하거나 AI가 레시피를 정리하면 PENDING이 되고, 잠시 뒤 이 작업이 벡터를 만든다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecipeEmbeddingJob {

	/** 한 번에 보내는 글 수. Ollama는 한 요청에 여러 글을 받는다 */
	static final int BATCH = 32;

	private final RecipeEmbeddingStore store;

	private final AiGateway gateway;

	private final AiProperties properties;

	/** 앱을 켤 때: 지금 모델로 만든 벡터가 없는 레시피(모델을 바꿨거나 실패한 것)를 다시 기다리게 한다 */
	@EventListener(ApplicationReadyEvent.class)
	public void resetForCurrentModel() {
		if (!gateway.embeddingEnabled()) {
			log.info("임베딩을 켜지 않아 메뉴 추천은 재료 이름 일치로만 레시피를 찾음 (AI_EMBEDDING_PROVIDER)");
			return;
		}
		int reset = store.resetMissing(properties.embeddingModel());
		if (reset > 0) {
			log.info("레시피 임베딩 다시 만들 것 {}개 (모델 {})", reset, properties.embeddingModel());
		}
	}

	@Scheduled(initialDelayString = "${app.recommend.embed-initial-delay}",
			fixedDelayString = "${app.recommend.embed-interval}")
	public void scheduled() {
		embedPending();
	}

	/**
	 * 기다리는 레시피가 없을 때까지 묶음으로 임베딩한다. 한 묶음이 실패하면 그 묶음의 실패를 세고 이번 차례는 멈춘다
	 * @return 이번에 만든 벡터 수
	 */
	public int embedPending() {
		if (!gateway.embeddingEnabled()) {
			return 0;
		}
		String model = properties.embeddingModel();
		int done = 0;
		while (true) {
			List<RecipeEmbeddingStore.Pending> batch = store.pending(BATCH);
			if (batch.isEmpty()) {
				break;
			}
			List<float[]> vectors;
			try {
				vectors = gateway.embed(AiFeature.EMBED, null, null,
						batch.stream().map(RecipeEmbeddingStore.Pending::text).toList());
			}
			catch (AiCallException ex) {
				log.warn("레시피 임베딩 실패 {}개 code={}", batch.size(), ex.getCode());
				store.failed(batch.stream().map(RecipeEmbeddingStore.Pending::recipeId).toList());
				break;
			}
			for (int i = 0; i < batch.size(); i++) {
				store.save(batch.get(i).recipeId(), model, vectors.get(i));
			}
			done += batch.size();
		}
		if (done > 0) {
			log.info("레시피 임베딩 {}개 만듦 (모델 {})", done, model);
		}
		return done;
	}

}
