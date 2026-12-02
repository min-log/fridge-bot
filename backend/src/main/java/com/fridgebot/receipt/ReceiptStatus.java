package com.fridgebot.receipt;

/** UPLOADED → PARSING → PARSED | FAILED. 확정(CONFIRMED)은 6주차 */
public enum ReceiptStatus {

	UPLOADED, PARSING, PARSED, FAILED, CONFIRMED

}
