package com.fridgebot.support;

import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 공개 레시피처럼 테스트끼리 같이 쓰는 데이터의 이름을 겹치지 않게 하는 접두어.
 * 재료 이름은 한글 위주로 맞추므로 한글 음절로 만든다. 14음절 5자리라 약 54만 가지
 */
public final class TestTags {

	private static final String SYLLABLES = "가나다라마바사아자차카타파하";

	private TestTags() {
	}

	public static String hangul() {
		return ThreadLocalRandom.current()
			.ints(5, 0, SYLLABLES.length())
			.mapToObj(i -> String.valueOf(SYLLABLES.charAt(i)))
			.collect(Collectors.joining());
	}

}
