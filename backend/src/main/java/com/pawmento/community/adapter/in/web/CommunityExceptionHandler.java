package com.pawmento.community.adapter.in.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.pawmento.community.application.exception.PetRequiredException;
import com.pawmento.global.error.ErrorCode;
import com.pawmento.global.error.ErrorResponse;

// 공통 권한 예외 처리보다 먼저 PET_REQUIRED 응답을 만든다.
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class CommunityExceptionHandler {

	@ExceptionHandler(PetRequiredException.class)
	ResponseEntity<ErrorResponse> handle(PetRequiredException e) {
		return ResponseEntity.status(HttpStatus.FORBIDDEN)
			.body(new ErrorResponse(ErrorCode.PET_REQUIRED, e.getMessage()));
	}

}
