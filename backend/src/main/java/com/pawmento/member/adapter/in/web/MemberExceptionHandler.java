package com.pawmento.member.adapter.in.web;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.pawmento.global.error.ErrorCode;
import com.pawmento.global.error.ErrorResponse;
import com.pawmento.member.application.exception.ConsentOutdatedException;
import com.pawmento.member.application.exception.InvalidCredentialsException;
import com.pawmento.member.application.exception.LocationConsentRequiredException;
import com.pawmento.member.application.exception.MemberSuspendedException;
import com.pawmento.member.application.exception.SocialLoginFailedException;

// 로그인 실패(401)는 공통 기본 예외로 다룰지 아직 정하지 않아 여기서 응답으로 바꾼다 (docs/backend-exceptions.md)
@RestControllerAdvice
class MemberExceptionHandler {

	private static final DateTimeFormatter SUSPENSION_END = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")
		.withZone(ZoneId.of("Asia/Seoul"));

	private final String contactEmail;

	MemberExceptionHandler(@Value("${pawmento.legal.contact-email}") String contactEmail) {
		this.contactEmail = contactEmail;
	}

	// #1017-R3 community·report의 쓰기에서 던진다. 끝나는 시각(한국 시간)·사유·이의 신청 경로를 알린다
	@ExceptionHandler(MemberSuspendedException.class)
	ResponseEntity<ErrorResponse> handle(MemberSuspendedException e) {
		String message = "이용이 제한된 계정이라 %s까지 글·댓글·좋아요·신고를 할 수 없어요. 사유: %s. 이의가 있으면 문의하기나 문의 이메일(%s)로 알려 주세요."
			.formatted(SUSPENSION_END.format(e.endsAt()), e.reason(), contactEmail);
		return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ErrorResponse(ErrorCode.MEMBER_SUSPENDED, message));
	}

	@ExceptionHandler(SocialLoginFailedException.class)
	ResponseEntity<ErrorResponse> handle(SocialLoginFailedException e) {
		return response(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, e);
	}

	@ExceptionHandler(InvalidCredentialsException.class)
	ResponseEntity<ErrorResponse> handle(InvalidCredentialsException e) {
		return response(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, e);
	}

	// #506-S4 화면은 이 코드를 보고 정책을 다시 불러 보여 준다
	@ExceptionHandler(ConsentOutdatedException.class)
	ResponseEntity<ErrorResponse> handle(ConsentOutdatedException e) {
		return response(HttpStatus.CONFLICT, ErrorCode.CONSENT_OUTDATED, e);
	}

	// #506-S15 다른 도메인의 위치 기능에서 던진다. 화면은 이 코드를 보고 위치정보 동의 시트를 띄운다
	@ExceptionHandler(LocationConsentRequiredException.class)
	ResponseEntity<ErrorResponse> handle(LocationConsentRequiredException e) {
		return response(HttpStatus.FORBIDDEN, ErrorCode.LOCATION_CONSENT_REQUIRED, e);
	}

	private ResponseEntity<ErrorResponse> response(HttpStatus status, ErrorCode code, RuntimeException e) {
		return ResponseEntity.status(status).body(new ErrorResponse(code, e.getMessage()));
	}

}
