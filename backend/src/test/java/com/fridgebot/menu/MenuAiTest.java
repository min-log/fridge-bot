package com.fridgebot.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import com.fridgebot.menu.NaverSearch.SearchResult;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MenuAiTest {

	final List<SearchResult> results = List.of(
			new SearchResult("집들이 음식 추천 밀푀유나베", "손님상에 좋은 밀푀유 나베와 월남쌈", "https://a"),
			new SearchResult("요리 초보도 쉽게 만드는 고구마 맛탕", "소갈비찜 만드는 법", "https://b"));

	@Test
	void keepsOnlyDishNamesFoundInSearchResultsOnce() {
		List<String> menus = MenuAi.validMenus(
				List.of("밀푀유나베", "밀푀유 나베", "월남쌈", "랍스터 구이", "소갈비찜", "갈", " ", "요리 초보도 쉽게 만드는 고구마 맛탕", "고구마 맛탕",
						"집들이 음식"),
				results, name -> false);

		assertThat(menus).containsExactly("밀푀유나베", "월남쌈", "소갈비찜", "고구마 맛탕");
	}

	@Test
	void dishesInOurRecipeDbCountAsFoundEvenIfNotInSearchResults() {
		List<String> menus = MenuAi.validMenus(List.of("잡채", "랍스터 구이"), results, Set.of("잡채")::contains);

		assertThat(menus).containsExactly("잡채");
	}

	@Test
	void stopsAtFiveAndDropsLongNames() {
		List<SearchResult> many = List.of(new SearchResult("가지볶음 나물무침 계란찜 된장국 김치전 잡채 아주아주긴이름의특별한요리입니다요", "", "https://c"));

		assertThat(MenuAi.validMenus(List.of("가지볶음", "나물무침", "계란찜", "된장국", "김치전", "잡채", "아주아주긴이름의특별한요리입니다요"),
				many, name -> false))
			.containsExactly("가지볶음", "나물무침", "계란찜", "된장국", "김치전");
		assertThat(MenuAi.validMenus(null, results, name -> false)).isEmpty();
	}

	@Test
	void readsMenuNamesFromSlightlyDifferentShapes() {
		MenuAi ai = new MenuAi(null, null, JsonMapper.builder().build());

		assertThat(ai.menuNames("{\"menus\":[\"잡채\",\"갈비찜\"]}")).containsExactly("잡채", "갈비찜");
		assertThat(ai.menuNames("[\"잡채\"]")).containsExactly("잡채");
		assertThat(ai.menuNames("{\"menus\":[{\"name\":\"잡채\"},{\"dish\":\"갈비찜\"},{\"x\":1}]}")).containsExactly("잡채", "갈비찜");
		assertThat(ai.menuNames("{\"dishes\":[\"월남쌈\"]}")).containsExactly("월남쌈");
		assertThat(ai.menuNames(MenuAi.stripCodeFence("```json\n{\"menus\":[\"잡채\"]}\n```"))).containsExactly("잡채");
		assertThat(ai.menuNames("메뉴는 잡채")).isEmpty();
	}

	@Test
	void contextNumbersResultsAndCutsLongSummaries() {
		String context = MenuAi.context(List.of(new SearchResult("제목", "가".repeat(300), "https://x")));

		assertThat(context).startsWith("검색 결과:\n1. 제목 — ").hasSize("검색 결과:\n1. 제목 — ".length() + 160 + 1);
	}

}
