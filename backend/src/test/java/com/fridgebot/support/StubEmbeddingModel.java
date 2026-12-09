package com.fridgebot.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * 통합 테스트용 임베딩 (1024차원). 글을 낱말로 나눠 낱말마다 정해진 칸을 올린다:
 * 같은 낱말을 많이 나눠 가진 글끼리 가깝다. 실패하게 하거나 받은 글을 볼 수 있다
 */
public class StubEmbeddingModel implements EmbeddingModel {

	public static final int DIMENSIONS = 1024;

	private final AtomicBoolean failing = new AtomicBoolean();

	private final List<String> texts = new CopyOnWriteArrayList<>();

	public void reset() {
		failing.set(false);
		texts.clear();
	}

	public void fail(boolean fail) {
		failing.set(fail);
	}

	public List<String> texts() {
		return texts;
	}

	@Override
	public EmbeddingResponse call(EmbeddingRequest request) {
		if (failing.get()) {
			throw new NonTransientAiException("테스트 임베딩 실패");
		}
		List<Embedding> embeddings = new ArrayList<>();
		List<String> inputs = request.getInstructions();
		for (int i = 0; i < inputs.size(); i++) {
			texts.add(inputs.get(i));
			embeddings.add(new Embedding(vector(inputs.get(i)), i));
		}
		return new EmbeddingResponse(embeddings);
	}

	@Override
	public float[] embed(Document document) {
		return vector(document.getText());
	}

	@Override
	public int dimensions() {
		return DIMENSIONS;
	}

	static float[] vector(String text) {
		float[] v = new float[DIMENSIONS];
		for (String word : text.split("[^가-힣A-Za-z0-9]+")) {
			if (!word.isEmpty()) {
				v[Math.floorMod(word.hashCode(), DIMENSIONS)] += 1f;
			}
		}
		double norm = 0;
		for (float x : v) {
			norm += x * x;
		}
		if (norm == 0) {
			v[0] = 1f;
			return v;
		}
		float n = (float) Math.sqrt(norm);
		for (int i = 0; i < v.length; i++) {
			v[i] /= n;
		}
		return v;
	}

	@TestConfiguration(proxyBeanMethods = false)
	public static class Config {

		@Bean
		StubEmbeddingModel stubEmbeddingModel() {
			return new StubEmbeddingModel();
		}

	}

}
