package com.fridgebot.common;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.ErrorResponse;

@RestControllerAdvice
public class ApiExceptionHandler {

	/** 같은 version으로 동시에 바꾼 경우 늦게 커밋한 쪽. 화면은 다시 조회해야 한다. */
	@ExceptionHandler(OptimisticLockingFailureException.class)
	public ErrorResponse handleOptimisticLock(OptimisticLockingFailureException ex) {
		return ApiException.conflict("VERSION_CONFLICT", "다른 곳에서 먼저 바뀌었습니다. 최신 내용을 확인해 주세요.");
	}

}
