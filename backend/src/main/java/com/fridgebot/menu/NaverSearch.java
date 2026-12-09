package com.fridgebot.menu;

import java.util.List;

/** 네이버 검색 API 블로그 검색 (ADR 0012). 제목·요약·링크만 쓰고 본문은 가져오지 않는다 */
public interface NaverSearch {

	/**
	 * @param display 가져올 결과 수 (1~100)
	 * @throws UnavailableException 키가 없거나, 하루 한도를 넘었거나, 네이버가 실패했을 때
	 */
	List<SearchResult> blog(String query, int display);

	/** 키가 있는가 */
	default boolean configured() {
		return true;
	}

	/** HTML 태그와 문자 참조를 걷어 낸 검색 결과 한 건 */
	record SearchResult(String title, String description, String link) {
	}

	class UnavailableException extends RuntimeException {

		private final String code;

		public UnavailableException(String code, String message, Throwable cause) {
			super(message, cause);
			this.code = code;
		}

		/** NAVER_NOT_CONFIGURED, NAVER_LIMIT, NAVER_ERROR */
		public String getCode() {
			return code;
		}

	}

}
