package com.fridgebot.common;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.ErrorResponse;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class ApiExceptionHandler {

	/** 같은 version으로 동시에 바꾼 경우 늦게 커밋한 쪽. 화면은 다시 조회해야 한다. */
	@ExceptionHandler(OptimisticLockingFailureException.class)
	public ErrorResponse handleOptimisticLock(OptimisticLockingFailureException ex) {
		return ApiException.conflict("VERSION_CONFLICT", "다른 곳에서 먼저 바뀌었습니다. 최신 내용을 확인해 주세요.");
	}

	/** 업로드 상한(spring.servlet.multipart)을 넘은 요청. 서비스의 10MB 검사와 같은 코드로 돌려준다 */
	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ErrorResponse handleMaxUploadSize(MaxUploadSizeExceededException ex) {
		return new ApiException(HttpStatus.CONTENT_TOO_LARGE, "IMAGE_TOO_LARGE", "이미지는 10MB까지 올릴 수 있습니다.");
	}

}
