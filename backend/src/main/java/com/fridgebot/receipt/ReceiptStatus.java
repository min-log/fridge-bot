package com.fridgebot.receipt;

/** UPLOADED → PARSING → PARSED | FAILED. PARSED → CONFIRMED (재고·지출에 반영, 되돌리지 않음) */
public enum ReceiptStatus {

	UPLOADED, PARSING, PARSED, FAILED, CONFIRMED

}
