package com.fridgebot.chat;

import java.math.BigDecimal;
import java.util.List;

import com.fridgebot.inventory.QuantityUnit;

public final class ChatViews {

	private ChatViews() {
	}

	/**
	 * 대화 답 하나.
	 * @param actions 모델이 만든 제안. 화면 버튼으로 사용자가 확정해야 반영된다 (설계 2.5: 쓰기는 제안만)
	 * @param recipes 질문에 맞춰 찾은 우리 레시피 (화면에 카드로). 없으면 빈 목록
	 * @param menuQuery 요리를 물었는데 우리 레시피가 없을 때 메뉴 추천(네이버 검색)에 넘길 말. 그 밖에는 null.
	 *     검색은 사용자가 눌렀을 때만 한다 (네이버 하루 한도)
	 * @param source AI, 또는 답할 수 없을 때 FALLBACK
	 */
	public record Answer(String text, List<Action> actions, List<RecipeCard> recipes, String menuQuery, String source) {
	}

	/** 누르면 레시피 화면. ownedCount: 냉장고에 있는 재료 수 */
	public record RecipeCard(Long recipeId, String title, int ingredientCount, int ownedCount) {
	}

	/** "계란 2개 먹은 걸로 하기": 확정하면 POST /api/items/{itemId}/consume {version, quantity: amount} */
	public record Action(String type, Long itemId, Long version, String name, BigDecimal amount, QuantityUnit unit) {

		static Action consume(Long itemId, Long version, String name, BigDecimal amount, QuantityUnit unit) {
			return new Action("CONSUME", itemId, version, name, amount, unit);
		}

	}

}
