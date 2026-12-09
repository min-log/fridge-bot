package com.fridgebot.menu;

import java.util.List;

/** 메뉴 찾기 API 응답 */
public final class MenuViews {

	private MenuViews() {
	}

	/** @param recipeId 우리 레시피 DB에 있으면 그 레시피. 없으면 null (고르면 새로 정리한다) */
	public record Menu(String name, Long recipeId) {
	}

	public record Link(String title, String url) {
	}

	/**
	 * @param menus 메뉴 후보. AI가 실패하면 비어 있고 links만 보여 준다
	 * @param links 네이버 검색 결과 (제목·링크)
	 */
	public record SearchResult(String question, List<Menu> menus, List<Link> links) {
	}

	/**
	 * @param recipeId 보여 줄 레시피. 만들지 못했으면 null이고 links만 보여 준다
	 * @param generated 이번에 AI가 새로 정리했는지
	 */
	/**
	 * @param available 지금 메뉴 찾기를 쓸 수 있는지
	 * @param reason 쓸 수 없는 이유: DAILY_LIMIT(오늘 검색 한도를 다 씀), NOT_CONFIGURED(검색 키 없음)
	 */
	public record Status(boolean available, String reason) {
	}

	public record Resolved(String menuName, Long recipeId, boolean generated, List<Link> links) {
	}

}
