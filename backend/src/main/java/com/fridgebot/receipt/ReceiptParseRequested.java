package com.fridgebot.receipt;

/** 커밋 뒤 비동기로 인식을 시작하라는 이벤트. userId는 사용량 기록에 남길 요청자 */
public record ReceiptParseRequested(Long receiptId, Long userId) {
}
