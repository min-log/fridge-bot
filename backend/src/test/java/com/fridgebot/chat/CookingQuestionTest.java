package com.fridgebot.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class CookingQuestionTest {

	@Test
	void findsCookingQuestionsAndTheIngredientsInThem() {
		assertThat(CookingQuestion.asksCooking("바나나로 만들수있는것")).isTrue();
		assertThat(CookingQuestion.ingredients("바나나로 만들수있는것")).containsExactly("바나나");
		assertThat(CookingQuestion.ingredients("두부랑 대파로 뭐 해먹지?")).containsExactly("두부", "대파");
		assertThat(CookingQuestion.ingredients("오늘 저녁 메뉴 추천해줘")).isEmpty();
		assertThat(CookingQuestion.asksCooking("계란 남았어?")).isFalse();
	}

	@Test
	void keepsIngredientsWhoseLastLetterLooksLikeAParticle() {
		// "포도"의 "도", "오이"의 "이"는 조사가 아니다
		assertThat(CookingQuestion.ingredients("오이 요리 알려줘")).containsExactly("오이");
		assertThat(CookingQuestion.searchNames("아보카도로 만들 수 있는 거")).containsExactly(List.of("아보카도", "아보카도로"));
		assertThat(CookingQuestion.searchNames("포도 레시피")).containsExactly(List.of("포도"));
		// 재료 낱말마다 후보를 묶는다: 레시피는 낱말마다 하나는 맞아야 한다
		assertThat(CookingQuestion.searchNames("두부랑 대파로")).containsExactly(List.of("두부", "두부랑"), List.of("대파", "대파로"));
		assertThat(CookingQuestion.ingredients("소고기 비빔밥 만들기")).containsExactly("소고기", "비빔밥");
	}

}
