package com.fridgebot.chat;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 요리를 묻는 질문인지, 묻는 재료가 무엇인지를 글에서 뽑는다 (모델 없이).
 * 작은 모델은 도구를 안 부르고 "버튼을 눌러 보세요"로 답할 때가 있어, 서버가 레시피를 미리 찾아 둔다
 */
final class CookingQuestion {

	private static final Pattern COOKING = Pattern.compile("만들|요리|레시피|해먹|해 먹|메뉴|반찬|간식|음식|먹을 ?만한|뭐 ?먹");

	/** 이 말이 든 낱말은 재료가 아니다 */
	private static final Pattern NOT_INGREDIENT = Pattern.compile(
			"만들|요리|레시피|해먹|메뉴|반찬|간식|음식|추천|냉장고|재료|있는|있어|있을|있나|없|알려|가능|먹을|먹고|먹어|먹지|먹으");

	/** 낱말 전체가 이것이면 재료가 아니다 */
	private static final Set<String> STOPWORDS = Set.of("수", "것", "거", "뭐", "뭘", "무엇", "어떤", "오늘", "내일", "저녁", "점심",
			"아침", "좀", "같이", "줘", "주세요", "할", "해", "해줘", "뭔가", "거리", "요", "나", "우리", "집", "그럼", "그거", "이거");

	/** 낱말 끝의 조사. 긴 것부터 */
	private static final List<String> PARTICLES = List.of("으로", "이랑", "하고", "에서", "로", "를", "을", "이", "가", "랑", "만",
			"도", "는", "은", "에", "와", "과", "의");

	private static final Set<String> SINGLE_OK = Set.of("파", "무", "배", "귤", "김", "밥", "떡", "굴", "게", "콩", "쌀", "잼");

	private CookingQuestion() {
	}

	static boolean asksCooking(String question) {
		return question != null && COOKING.matcher(question).find();
	}

	/** 질문에 나온 재료 이름들 (조사를 뗀 것). 없으면 빈 목록 */
	static List<String> ingredients(String question) {
		return words(question).map(CookingQuestion::stripParticle).filter(CookingQuestion::looksLikeIngredient).distinct().limit(5).toList();
	}

	/**
	 * 낱말마다 레시피를 찾을 이름 후보: 조사를 뗀 것과 원래 낱말 둘 다.
	 * "포도", "아보카도"처럼 끝 글자가 조사와 같은 재료가 있어, 틀린 쪽은 맞는 레시피가 없어 걸러진다
	 */
	static List<List<String>> searchNames(String question) {
		return words(question).filter(w -> !NOT_INGREDIENT.matcher(w).find())
			.filter(w -> looksLikeIngredient(stripParticle(w)))
			.map(w -> Stream.of(stripParticle(w), w).filter(CookingQuestion::looksLikeIngredient).distinct().toList())
			.distinct()
			.limit(5)
			.toList();
	}

	private static Stream<String> words(String question) {
		return question == null ? Stream.empty()
				: Arrays.stream(question.split("[\\s,.?!~·/]+")).map(String::strip).filter(w -> !w.isEmpty());
	}

	private static boolean looksLikeIngredient(String w) {
		return !w.isEmpty() && !STOPWORDS.contains(w) && !NOT_INGREDIENT.matcher(w).find()
				&& (w.length() > 1 || SINGLE_OK.contains(w));
	}

	private static String stripParticle(String word) {
		for (String particle : PARTICLES) {
			if (word.length() > particle.length() && word.endsWith(particle)) {
				String stripped = word.substring(0, word.length() - particle.length());
				return stripped.length() > 1 || SINGLE_OK.contains(stripped) ? stripped : word;
			}
		}
		return word;
	}

}
