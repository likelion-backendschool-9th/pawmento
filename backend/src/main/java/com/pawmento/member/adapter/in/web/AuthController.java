package com.pawmento.member.adapter.in.web;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.CookieValue;

import com.pawmento.global.error.ErrorCode;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.in.LoginMemberCommand;
import com.pawmento.member.application.port.in.SocialLoginMemberCommand;
import com.pawmento.member.application.port.in.LoginMemberResult;
import com.pawmento.member.application.port.in.LoginMemberUseCase;
import com.pawmento.member.application.port.in.SignUpMemberCommand;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.member.application.port.in.ResetPasswordCommand;
import com.pawmento.member.application.port.in.ResetPasswordUseCase;
import com.pawmento.member.application.port.in.SocialLoginMemberUseCase;
import com.pawmento.member.application.port.in.SendEmailVerificationCommand;
import com.pawmento.member.application.port.in.SendEmailVerificationUseCase;
import com.pawmento.member.application.port.in.ConfirmEmailVerificationCommand;
import com.pawmento.member.application.port.in.ConfirmEmailVerificationUseCase;
import com.pawmento.member.application.port.in.SignUpConsent;
import com.pawmento.member.application.port.in.RestoreMemberCommand;
import com.pawmento.member.application.port.in.RestoreMemberUseCase;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

// 로그인 없이 부르는 경로다 (global.security.PublicEndpoints)
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
class AuthController {

	private static final String WITHDRAWAL_PENDING_MESSAGE = "탈퇴를 신청한 계정이에요. 복구하면 다시 쓸 수 있어요.";

	private final SignUpMemberUseCase signUpMemberUseCase;

	private final LoginMemberUseCase loginMemberUseCase;

	private final SocialLoginMemberUseCase socialLoginMemberUseCase;

	private final SendEmailVerificationUseCase sendEmailVerificationUseCase;

	private final ConfirmEmailVerificationUseCase confirmEmailVerificationUseCase;

	private final ResetPasswordUseCase resetPasswordUseCase;

	private final RestoreMemberUseCase restoreMemberUseCase;

	private final AccessTokenCookie accessTokenCookie;

	private final RestoreCookie restoreCookie;

	private final MemberResponses memberResponses;

	// 가입만 하고 로그인 상태로 만들지는 않는다. 이어서 로그인을 부른다
	@PostMapping("/signup")
	ResponseEntity<MemberResponse> signUp(@Valid @RequestBody SignUpMemberRequest request) {
		SignUpConsent consent = request.consent() == null ? null
				: new SignUpConsent(request.consent().version(), request.consent().agreed());
		MemberResponse member = memberResponses.of(signUpMemberUseCase
				.signUp(new SignUpMemberCommand(request.email(), request.password(), request.nickname(),
						request.verificationToken(), consent)));
		return ResponseEntity.status(HttpStatus.CREATED).body(member);
	}

	@PostMapping("/email-verifications")
	ResponseEntity<EmailVerificationResponse> sendEmailVerification(
		@Valid @RequestBody SendEmailVerificationRequest request,
		@RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
			EmailVerificationResponse response = EmailVerificationResponse.from(sendEmailVerificationUseCase
					.send(new SendEmailVerificationCommand(request.email(), request.purpose(), userAgent)));
			return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
		}

	// 맞는 번호면 가입에 한 번 쓸 토큰을 준다. 틀리거나 만료됐으면 이유를 구별하지 않고 같은 400이다
	@PostMapping("/email-verifications/confirm")
	ResponseEntity<VerificationTokenResponse> confirmEmailVerification(
			@Valid @RequestBody ConfirmEmailVerificationRequest request) {
		VerificationTokenResponse response = VerificationTokenResponse.from(confirmEmailVerificationUseCase
				.confirm(new ConfirmEmailVerificationCommand(request.email(), request.purpose(), request.code())));
		return ResponseEntity.ok(response);
	}

	// #280-R8 인증 토큰으로 비밀번호를 바꾸거나 처음 정한다. 로그인 상태로 만들지는 않는다. 화면이 이어서 로그인을 부른다
	@PostMapping("/password-reset")
	ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
			@RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
		resetPasswordUseCase.reset(new ResetPasswordCommand(request.email(), request.verificationToken(),
				request.newPassword(), userAgent));
		return ResponseEntity.noContent().build();
	}

	// 토큰은 응답 본문에 싣지 않고 HttpOnly 쿠키로만 내린다
	@PostMapping("/login")
	ResponseEntity<?> login(@Valid @RequestBody LoginMemberRequest request, HttpServletRequest httpRequest) {
		LoginMemberResult result = loginMemberUseCase
				.login(new LoginMemberCommand(request.email(), request.password()));
		return loginResponse(result, httpRequest);
	}

	// 처음 로그인하면 가입도 함께 된다. 토큰은 로그인과 같이 HttpOnly 쿠키로만 내린다.
	// 지원하지 않는 provider는 400, 다른 방법으로 가입된 이메일은 409, 제공자 인증 실패는 401
	@PostMapping("/oauth/{provider}")
	ResponseEntity<?> socialLogin(@PathVariable String provider,
			@Valid @RequestBody SocialLoginMemberRequest request, HttpServletRequest httpRequest) {
		LoginMemberResult result = socialLoginMemberUseCase.login(
			new SocialLoginMemberCommand(provider, request.code(), request.state(), request.redirectUri()));
		return loginResponse(result, httpRequest);
	}

	// 복구 안내 때 받은 MEMBER_RESTORE 쿠키로 복구하고 로그인한다. 복구 쿠키는 지운다 (#155-S11).
	// 본문은 없지만 로그아웃처럼 Content-Type: application/json을 요구해, 다른 사이트의 폼이 복구를 시키지 못하게 한다
	// 본문의 restoreKey는 복구 안내(409)에서 받은 값이다. 쿠키의 토큰과 같은 로그인 시도일 때만 복구한다 (#701-S7)
	@PostMapping(path = "/restore", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<MemberResponse> restore(@CookieValue(name = RestoreCookie.NAME, required = false) String restoreToken,
			@Valid @RequestBody RestoreMemberRequest request, HttpServletRequest httpRequest) {
		LoginMemberResult result = restoreMemberUseCase.restore(new RestoreMemberCommand(restoreToken, request.restoreKey()));
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, accessTokenCookie.issue(result.accessToken(), httpRequest).toString())
				.header(HttpHeaders.SET_COOKIE, restoreCookie.expire(httpRequest).toString())
				.body(memberResponses.of(result.member()));
	}

	// 쿠키를 지운다. 서버는 토큰을 저장하지 않으므로 이미 발급된 토큰 자체는 만료 시간까지 유효하다.
	// 본문은 없지만 Content-Type: application/json을 요구한다. 다른 사이트의 HTML 폼은 이 형식으로 보낼 수 없어,
	// 폼을 자동 제출시켜 사용자를 강제로 로그아웃시키는 요청이 415로 거부된다
	@PostMapping(path = "/logout", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> logout(HttpServletRequest httpRequest) {
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, accessTokenCookie.expire(httpRequest).toString()).build();
	}

	// 로그인됨이면 200과 ACCESS_TOKEN, 복구 필요면 409와 MEMBER_RESTORE를 내린다.
	// 공통 예외 처리로는 409에 쿠키를 붙일 수 없어 여기서 만든다 (#155-S8, #155-S9)
	private ResponseEntity<?> loginResponse(LoginMemberResult result, HttpServletRequest httpRequest) {
		if (result.needsRestore()) {
			LoginMemberResult.RestoreRequired restore = result.restore();
			return ResponseEntity.status(HttpStatus.CONFLICT)
					.header(HttpHeaders.SET_COOKIE,
							restoreCookie.issue(restore.restoreToken(), restore.validFor(), httpRequest).toString())
					.body(new WithdrawalPendingResponse(ErrorCode.WITHDRAWAL_PENDING.name(), WITHDRAWAL_PENDING_MESSAGE,
							restore.restoreKey(), restore.withdrawnAt(), restore.restoreDeadline()));
		}
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, accessTokenCookie.issue(result.accessToken(), httpRequest).toString())
				.body(memberResponses.of(result.member()));
	}

}
