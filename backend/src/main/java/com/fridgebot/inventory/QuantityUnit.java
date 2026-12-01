package com.fridgebot.inventory;

/** 수량 단위. 자유 입력 대신 목록으로 받아 통계·영수증 인식 결과를 맞추기 쉽게 한다 (개, g, kg, ml, L, 봉, 팩, 묶음). */
public enum QuantityUnit {

	PIECE, G, KG, ML, L, BAG, PACK, BUNCH

}
