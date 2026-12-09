package com.pawmento.member.adapter.in.web;



import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.global.security.LoginMember;
import com.pawmento.member.application.port.in.AgreeConsentCommand;
import com.pawmento.member.application.port.in.AgreeConsentUseCase;
import com.pawmento.member.application.port.in.AgreeLocationConsentCommand;
import com.pawmento.member.application.port.in.AgreeLocationConsentUseCase;
import com.pawmento.member.application.port.in.ChangeMemberNicknameCommand;
import com.pawmento.member.application.port.in.ChangeMemberNicknameUseCase;
import com.pawmento.member.application.port.in.DeclineConsentUseCase;
import com.pawmento.member.application.port.in.GetFeedProfileUseCase;
import com.pawmento.member.application.port.in.GetMemberProfileQuery;
import com.pawmento.member.application.port.in.GetMemberProfileUseCase;
import com.pawmento.member.application.port.in.GetMemberQuery;
import com.pawmento.member.application.port.in.GetMemberUseCase;
import com.pawmento.member.application.port.in.IssueSocialLinkStateCommand;
import com.pawmento.member.application.port.in.IssueSocialLinkStateUseCase;
import com.pawmento.member.application.port.in.LinkSocialAccountCommand;
import com.pawmento.member.application.port.in.LinkSocialAccountUseCase;
import com.pawmento.member.application.port.in.ListSocialAccountsUseCase;
import com.pawmento.member.application.port.in.MemberProfileResult;
import com.pawmento.member.application.port.in.RevokeLocationConsentUseCase;
import com.pawmento.member.application.port.in.SocialLinkStateResult;
import com.pawmento.member.application.port.in.UnlinkSocialAccountCommand;
import com.pawmento.member.application.port.in.UnlinkSocialAccountUseCase;
import com.pawmento.member.application.port.in.UpdateFeedProfileCommand;
import com.pawmento.member.application.port.in.UpdateFeedProfileUseCase;
import com.pawmento.member.application.port.in.WithdrawMemberCommand;
import com.pawmento.member.application.port.in.WithdrawMemberUseCase;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/members")
@RequiredArgsConstructor
class MemberController {
	private final GetMemberUseCase getMemberUseCase;
	private final GetMemberProfileUseCase getMemberProfileUseCase;
	private final ChangeMemberNicknameUseCase changeMemberNicknameUseCase;
	private final WithdrawMemberUseCase withdrawMemberUseCase;
	private final AccessTokenCookie accessTokenCookie;
	private final AgreeConsentUseCase agreeConsentUseCase;
	private final DeclineConsentUseCase declineConsentUseCase;
	private final AgreeLocationConsentUseCase agreeLocationConsentUseCase;
	private final RevokeLocationConsentUseCase revokeLocationConsentUseCase;
	private final MemberResponses memberResponses;
	private final ListSocialAccountsUseCase listSocialAccountsUseCase;
	private final IssueSocialLinkStateUseCase issueSocialLinkStateUseCase;
	private final SocialLinkCookie socialLinkCookie;
	private final LinkSocialAccountUseCase linkSocialAccountUseCase;
	private final UnlinkSocialAccountUseCase unlinkSocialAccountUseCase;
	private final UpdateFeedProfileUseCase updateFeedProfileUseCase;
	private final GetFeedProfileUseCase getFeedProfileUseCase;

	@GetMapping("/me")
	MemberResponse me(@LoginMember Long memberId) {
		return memberResponses.of(getMemberUseCase.get(new GetMemberQuery(memberId)));
	}

	// #109-S5 내 로그인 방법 목록. 연결·해제 API도 이 컨트롤러에 둔다 (컨트롤러는 도메인에 하나)
	@GetMapping("/me/social-accounts")
	SocialAccountsResponse socialAccounts(@LoginMember Long memberId) {
		return SocialAccountsResponse.from(listSocialAccountsUseCase.list(memberId));
	}

	// #109-R4 소셜 계정 연결 시작. 본문이 없어도 로그아웃처럼 JSON 형식을 요구해 다른 사이트의 폼이 시작시키지 못하게 한다.
	// 요청에 이미 SOCIAL_LINK 쿠키가 있으면 그 브라우저가 전에 시작한 연결을 무효로 한다. state는 본문, 브라우저 확인값은 쿠키로만 준다
	@PostMapping(path = "/me/social-accounts/{provider}/link-state", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<SocialLinkStateResponse> issueSocialLinkState(@LoginMember Long memberId,
			@PathVariable String provider,
			@CookieValue(name = SocialLinkCookie.NAME, required = false) String previousBrowserToken,
			HttpServletRequest httpRequest) {
		SocialLinkStateResult result = issueSocialLinkStateUseCase
			.issue(new IssueSocialLinkStateCommand(memberId, provider, previousBrowserToken));
		return ResponseEntity.ok()
			.header(HttpHeaders.SET_COOKIE,
					socialLinkCookie.issue(result.browserToken(), result.validFor(), httpRequest).toString())
			.body(new SocialLinkStateResponse(result.state()));
	}

	// #109-R4 소셜 계정 연결 완료. SOCIAL_LINK 쿠키와 본문의 state로 지금 로그인한 회원이 이 브라우저에서 시작한 연결인지 확인한다.
	// 성공·실패와 상관없이 SOCIAL_LINK 쿠키는 지우지 않는다. 그사이 같은 브라우저에서 새로 시작한 연결의 쿠키까지 지울 수 있다 (#109-S21)
	@PostMapping(path = "/me/social-accounts/{provider}", consumes = MediaType.APPLICATION_JSON_VALUE)
	SocialAccountsResponse linkSocialAccount(@LoginMember Long memberId, @PathVariable String provider,
			@CookieValue(name = SocialLinkCookie.NAME, required = false) String browserToken,
			@Valid @RequestBody LinkSocialAccountRequest request) {
		return SocialAccountsResponse.from(linkSocialAccountUseCase.link(new LinkSocialAccountCommand(memberId,
				provider, request.code(), request.state(), request.redirectUri(), browserToken)));
	}

	// #109-R5 소셜 계정 해제. 로그인 방법이 하나 이상 남을 때만 뗀다. 연결되지 않은 제공자도 204다.
	// 본문은 없지만 다른 변경 요청처럼 JSON 형식을 요구한다 (#109-S10)
	@DeleteMapping(path = "/me/social-accounts/{provider}", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> unlinkSocialAccount(@LoginMember Long memberId, @PathVariable String provider) {
		unlinkSocialAccountUseCase.unlink(new UnlinkSocialAccountCommand(memberId, provider));
		return ResponseEntity.noContent().build();
	}

	@PatchMapping("/me")
	MemberResponse changeNickname(@LoginMember Long memberId, @Valid @RequestBody UpdateMemberNicknameRequest request) {
		return memberResponses.of(changeMemberNicknameUseCase
				.changeNickname(new ChangeMemberNicknameCommand(memberId, request.nickname())));
	}

	// 피드 프로필의 소개·프로필 사진·커버 사진을 한 번에 저장한다. 사진은 MEMBER_PROFILE로 올린 자산 id다 (#1096)
	@PatchMapping("/me/profile")
	ResponseEntity<Void> updateFeedProfile(@LoginMember Long memberId, @Valid @RequestBody UpdateFeedProfileRequest request) {
		updateFeedProfileUseCase.update(new UpdateFeedProfileCommand(memberId, request.bio(), request.avatarAssetId(),
				request.coverAssetId()));
		return ResponseEntity.noContent().build();
	}

	// 다른 회원의 피드를 열 때 닉네임#태그로 찾는다. 없거나 탈퇴 대기 회원이면 404다 (#361-S1, #361-S2)
	// 닉네임은 저장할 때(Member.requireNickname)처럼 앞뒤 공백을 지우고 찾는다
	@GetMapping("/profile")
	MemberProfileResponse profile(@Valid MemberProfileRequest request) {
		MemberProfileResult member = getMemberProfileUseCase
				.get(new GetMemberProfileQuery(request.nickname().strip(), request.tag()));
		// 피드 프로필(소개·사진)도 함께 준다 (#1096)
		return MemberProfileResponse.from(member, getFeedProfileUseCase.get(member.memberId()));
	}

	// 본인을 한 번 더 확인하고 탈퇴 대기로 바꾼 뒤 쿠키를 지운다. 행은 30일 보관한다 (#155-S1, #155-S27).
	// 로그아웃처럼 Content-Type: application/json을 요구해, 다른 사이트의 폼으로 강제 탈퇴시키는 요청을 415로 막는다 (#155-S3)
	@DeleteMapping(path = "/me", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> withdraw(@LoginMember Long memberId, @Valid @RequestBody WithdrawMemberRequest request,
			HttpServletRequest httpRequest) {
		withdrawMemberUseCase.withdraw(new WithdrawMemberCommand(memberId, request.memberId(), request.password(), request.email(),
				request.transfers() == null ? null : request.transfers().stream()
						.map(t -> t == null ? null : new WithdrawMemberCommand.PetTransfer(t.petId(), t.toMemberId()))
						.toList()));
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, accessTokenCookie.expire(httpRequest).toString()).build();
	}

	// 막힌 회원이 지금 버전 약관에 동의한다. 다시 로그인하지 않아도 같은 쿠키로 다른 API를 쓸 수 있다 (#506-S9)
	@PostMapping("/me/consents")
	ResponseEntity<Void> agreeConsent(@LoginMember Long memberId, @RequestBody AgreeConsentRequest request) {
		agreeConsentUseCase.agree(new AgreeConsentCommand(memberId, request.version(), request.agreed()));
		return ResponseEntity.noContent().build();
	}

	// 동의하지 않음. 막 가입한 회원(0)은 바로 지우고, 누구든 쿠키를 지워 로그인 화면으로 보낸다 (#506-S10).
	// 탈퇴처럼 계정을 지울 수 있어 Content-Type: application/json을 요구한다. 다른 사이트의 폼 요청은 415로 막힌다 (#155-S3과 같음)
	@PostMapping(path = "/me/consents/decline", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> declineConsent(@LoginMember Long memberId, HttpServletRequest httpRequest) {
		declineConsentUseCase.decline(memberId);
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, accessTokenCookie.expire(httpRequest).toString()).build();
	}

	// 위치 기능을 처음 쓸 때 위치정보 이용약관에 동의한다 (#506-S14)
	@PostMapping("/me/consents/location")
	ResponseEntity<Void> agreeLocationConsent(@LoginMember Long memberId,
			@RequestBody AgreeLocationConsentRequest request) {
		agreeLocationConsentUseCase.agree(new AgreeLocationConsentCommand(memberId, request.version()));
		return ResponseEntity.noContent().build();
	}

	// 위치정보 이용약관 동의를 철회한다. 그 뒤 위치 기능은 다시 동의해야 쓸 수 있다 (#506-S16)
	@DeleteMapping("/me/consents/location")
	ResponseEntity<Void> revokeLocationConsent(@LoginMember Long memberId) {
		revokeLocationConsentUseCase.revoke(memberId);
		return ResponseEntity.noContent().build();
	}
}
