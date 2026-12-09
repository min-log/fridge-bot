package com.fridgebot.recommend;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class RecommendAiTest {

	RecommendAi ai = new RecommendAi(null, null, JsonMapper.builder().build());

	@Test
	void keepsOnlyCandidatesWithReasonsOnceAndAtMostThree() {
		String text = """
				```json
				{"picks":[{"id":1,"reason":"두부를 먼저 써요"},{"id":9,"reason":"후보 아님"},{"id":1,"reason":"겹침"},
				 {"id":2,"reason":""},{"id":3,"reason":"간단해요"},{"id":4,"reason":"넷째"},{"id":5,"reason":"다섯째"}]}
				```""";

		assertThat(ai.picks(text, Set.of(1L, 2L, 3L, 4L, 5L))).containsExactly(java.util.Map.entry(1L, "두부를 먼저 써요"),
				java.util.Map.entry(3L, "간단해요"), java.util.Map.entry(4L, "넷째"));
		assertThat(ai.picks("[{\"id\":2,\"reason\":\"배열로 답함\"}]", Set.of(2L))).containsKey(2L);
		assertThat(ai.picks("모르겠어요", Set.of(1L))).isEmpty();
	}

	@Test
	void reasonsNeverShowTheInternalRecipeNumber() {
		String text = "{\"picks\":[{\"id\":7,\"reason\":\"번호 7의 된장국이 어울립니다\"},{\"id\":3,\"reason\":\"3번 레시피는 두부를 써요\"}]}";

		assertThat(ai.picks(text, Set.of(3L, 7L))).containsExactly(java.util.Map.entry(7L, "된장국이 어울립니다"),
				java.util.Map.entry(3L, "두부를 써요"));
		assertThat(RecommendAi.reason("두부 2개를 써요")).isEqualTo("두부 2개를 써요");
	}

	@Test
	void promptListsWhatEachCandidateHasAndLacks() {
		String text = RecommendAi.userText(List.of("두부"),
				List.of(new Candidate(7L, "두부조림", 3, List.of("두부"), List.of("두부"), List.of("간장"), 0)));

		assertThat(text).contains("유통기한이 가까운 재료: 두부")
			.contains("- 번호 7: 두부조림 / 있는 재료: 두부 (임박: 두부) / 없는 재료: 간장");
	}

}
