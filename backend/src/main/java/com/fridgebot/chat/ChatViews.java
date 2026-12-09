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
	 * @param source AI, 또는 답할 수 없을 때 FALLBACK
	 */
	public record Answer(String text, List<Action> actions, String source) {
	}

	/** "계란 2개 먹은 걸로 하기": 확정하면 POST /api/items/{itemId}/consume {version, quantity: amount} */
	public record Action(String type, Long itemId, Long version, String name, BigDecimal amount, QuantityUnit unit) {

		static Action consume(Long itemId, Long version, String name, BigDecimal amount, QuantityUnit unit) {
			return new Action("CONSUME", itemId, version, name, amount, unit);
		}

	}

}
