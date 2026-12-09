package com.fridgebot.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.fridgebot.menu.NaverSearch.SearchResult;
import org.junit.jupiter.api.Test;

class MenuAiTest {

	final List<SearchResult> results = List.of(
			new SearchResult("집들이 음식 추천 밀푀유나베", "손님상에 좋은 밀푀유 나베와 월남쌈", "https://a"),
			new SearchResult("초간단 소갈비찜 황금레시피", "갈비찜 만드는 법", "https://b"));

	@Test
	void keepsOnlyNamesFoundInSearchResultsOnceAndAtMostFive() {
		List<String> menus = MenuAi.validMenus(List.of("밀푀유나베", "밀푀유 나베", "월남쌈", "랍스터 구이", "소갈비찜", "갈", " "),
				results);

		assertThat(menus).containsExactly("밀푀유나베", "월남쌈", "소갈비찜");
	}

	@Test
	void stopsAtFiveAndDropsLongNames() {
		List<SearchResult> many = List.of(new SearchResult("가지볶음 나물무침 계란찜 된장국 김치전 잡채 아주아주긴이름의특별한요리입니다요", "", "https://c"));

		assertThat(MenuAi.validMenus(List.of("가지볶음", "나물무침", "계란찜", "된장국", "김치전", "잡채", "아주아주긴이름의특별한요리입니다요"),
				many))
			.containsExactly("가지볶음", "나물무침", "계란찜", "된장국", "김치전");
		assertThat(MenuAi.validMenus(null, results)).isEmpty();
	}

	@Test
	void contextNumbersResultsAndCutsLongSummaries() {
		String context = MenuAi.context(List.of(new SearchResult("제목", "가".repeat(300), "https://x")));

		assertThat(context).startsWith("검색 결과:\n1. 제목 — ").hasSize("검색 결과:\n1. 제목 — ".length() + 160 + 1);
	}

}
