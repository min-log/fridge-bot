package com.fridgebot.inventory;

/** 재고 변경 종류. DELETE는 잘못 등록한 재고를 지운 기록이라 사용·폐기 통계에서 뺀다. */
public enum InventoryEventType {

	ADD, CONSUME, DISCARD, ADJUST, DELETE

}
