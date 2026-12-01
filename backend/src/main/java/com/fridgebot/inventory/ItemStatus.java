package com.fridgebot.inventory;

/**
 * ACTIVE 보관 중, CONSUMED 다 먹음, DISCARDED 버림,
 * DELETED 잘못 등록해 지움 (사용·폐기 통계에서 제외).
 */
public enum ItemStatus {

	ACTIVE, CONSUMED, DISCARDED, DELETED

}
