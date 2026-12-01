package com.fridgebot.ai;

/** AI를 부르는 기능. 사용자 한 명의 하루 호출 제한을 함께 둔다 (설계 6.1의 초안 값). */
public enum AiFeature {

	RECEIPT(20), CHAT(50), RECOMMEND(20), EMBED(Integer.MAX_VALUE), MENU(20), RECIPE_GEN(10);

	private final int dailyLimitPerUser;

	AiFeature(int dailyLimitPerUser) {
		this.dailyLimitPerUser = dailyLimitPerUser;
	}

	public int dailyLimitPerUser() {
		return dailyLimitPerUser;
	}

}
