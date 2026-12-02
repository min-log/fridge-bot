package com.fridgebot.ai;

/**
 * AI 호출이 끝내 실패함. {@code code}는 ai_usage_logs.error_code와 기능별 실패 사유에 그대로 쓴다.
 * 예: BUDGET_EXCEEDED, AI_TIMEOUT, AI_RATE_LIMITED, AI_SERVER_ERROR, AI_REJECTED, AI_REFUSED
 */
public class AiCallException extends RuntimeException {

	private final String code;

	public AiCallException(String code, String message, Throwable cause) {
		super(message, cause);
		this.code = code;
	}

	public String getCode() {
		return code;
	}

}
