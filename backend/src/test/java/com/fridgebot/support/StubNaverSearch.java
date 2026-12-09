package com.fridgebot.support;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import com.fridgebot.menu.NaverSearch;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 통합 테스트용 네이버 검색. 정해 둔 순서대로 결과를 주거나 실패하고, 받은 검색어를 기록한다 */
public class StubNaverSearch implements NaverSearch {

	private final Queue<Supplier<List<SearchResult>>> script = new ConcurrentLinkedQueue<>();

	private final List<String> queries = new CopyOnWriteArrayList<>();

	public void reset() {
		script.clear();
		queries.clear();
	}

	public StubNaverSearch thenReturn(List<SearchResult> results) {
		script.add(() -> results);
		return this;
	}

	public StubNaverSearch thenUnavailable(String code) {
		script.add(() -> {
			throw new UnavailableException(code, "테스트", null);
		});
		return this;
	}

	public List<String> queries() {
		return queries;
	}

	@Override
	public List<SearchResult> blog(String query, int display) {
		queries.add(query);
		Supplier<List<SearchResult>> next = script.poll();
		return next == null ? List.of() : next.get();
	}

	@TestConfiguration(proxyBeanMethods = false)
	public static class Config {

		@Bean
		@Primary
		StubNaverSearch stubNaverSearch() {
			return new StubNaverSearch();
		}

	}

}
