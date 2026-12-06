package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.pawmento.member.application.exception.DuplicateEmailException;
import com.pawmento.member.application.exception.DuplicateMemberTagException;
import com.pawmento.member.application.exception.DuplicateSocialAccountException;
import com.pawmento.member.application.exception.SocialEmailConflictException;
import com.pawmento.member.application.exception.SocialLoginFailedException;
import com.pawmento.member.application.exception.UnsupportedSocialProviderException;
import com.pawmento.member.application.exception.WithdrawnEmailConflictException;
import com.pawmento.member.application.port.in.LoginMemberResult;
import com.pawmento.member.application.port.in.MemberResult;
import com.pawmento.member.application.port.in.SocialLoginMemberCommand;
import com.pawmento.member.application.port.in.SocialLoginMemberUseCase;
import com.pawmento.member.application.port.out.EncryptSocialTokenPort;
import com.pawmento.member.application.port.out.ExistsMemberPort;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.LoadSocialProfilePort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.application.port.out.SaveSocialRefreshTokenPort;
import com.pawmento.member.application.port.out.SocialProfile;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SocialLoginMemberService implements SocialLoginMemberUseCase {

	private static final int MAX_SAVE_ATTEMPTS = 3;

	private final LoadSocialProfilePort loadSocialProfilePort;

	private final LoadMemberPort loadMemberPort;

	private final ExistsMemberPort existsMemberPort;

	private final SaveMemberPort saveMemberPort;

	private final IssueTokenPort issueTokenPort;

	private final Clock clock;

	private final MemberTagGenerator tagGenerator;

	private final RestoreGuidance restoreGuidance;

	private final EncryptSocialTokenPort encryptSocialTokenPort;

	private final SaveSocialRefreshTokenPort saveSocialRefreshTokenPort;

	private final ConsentGateSwitch consentGate;

	// 제공자 HTTP 호출이 끼어 있어 메서드 전체에 @Transactional을 걸지 않는다.
	// 외부 응답을 기다리는 동안 DB 연결을 붙잡지 않기 위해서다
	@Override
	public LoginMemberResult login(SocialLoginMemberCommand command) {
		Optional<AuthProvider> found = AuthProvider.findSocial(command.provider());
		if (found.isEmpty()) {
			throw new UnsupportedSocialProviderException();
		}
		AuthProvider provider = found.get();

		SocialProfile profile = loadSocialProfilePort.load(provider, command.code(), command.state(),
				command.redirectUri());

		Optional<Member> existing = loadMemberPort.loadByProvider(provider, profile.providerUserId());
		Member member;
		if (existing.isPresent()) {
			member = existing.get();
		} else {
			member = register(profile);
		}

		storeRefreshToken(profile);

		// 제공자 인증을 마친 탈퇴 대기 회원에게는 로그인 대신 복구를 안내한다. 새 가입이 아니다 (#155-S9).
		// 마감이 지났으면 없는 계정처럼 401이다 (#155-S22)
		if (member.isWithdrawn()) {
			return restoreGuidance.offer(member, Instant.now(clock))
					.orElseThrow(() -> new SocialLoginFailedException("로그인할 수 없는 계정입니다."));
		}

		String accessToken = issueTokenPort.issue(member.getId(), member.getRole(), member.getAuthVersion());
		return LoginMemberResult.loggedIn(accessToken, MemberResult.from(member));
	}

	private Member register(SocialProfile profile) {
		if (profile.email() == null || profile.email().isBlank()) {
			throw new SocialLoginFailedException("이메일 제공에 동의해야 가입할 수 있습니다.");
		}
		// 같은 이메일의 회원이 있어도, 같은 소셜 계정의 다른 요청이 방금 가입한 것일 수 있다 (#40-S15).
		// 그 계정이면 그 회원으로 로그인하고, 아니면 다른 방법으로 가입된 이메일이므로 409 (계정 선점 방지)
		String email = Member.normalizeEmail(profile.email());
		if (existsMemberPort.existsByEmail(email)) {
			return loadMemberPort.loadByProvider(profile.provider(), profile.providerUserId())
					.orElseThrow(() -> existsMemberPort.existsWithdrawnByEmail(email)
							? new WithdrawnEmailConflictException()
							: new SocialEmailConflictException());
		}
		String nickname = Member.socialNickname(profile.nickname());
		for (int attempt = 1; ; attempt++) {
			Member member = Member.registerSocial(profile.email(), nickname, tagGenerator.next(nickname),
				Instant.now(clock));
			// #506-S5 막기가 켜져 있을 때만 동의 대기(0)로 둔다. 꺼져 있으면 기존 회원처럼 null이다 (#519 리뷰)
			if (consentGate.enabled()) {
				member.awaitConsent();
				member.awaitSignupCompletion();
			}
			// 막기가 꺼져 있으면 동의가 가입 조건이 아니라 회원을 만든 이 시각에 가입을 마친 것으로 센다 (#751-R1, #815)
			else {
				member.completeSignup(member.getCreatedAt());
			}
			try {
				return saveMemberPort.saveSocial(member, profile.provider(), profile.providerUserId());
			}
			catch (DuplicateMemberTagException e) {
				// 같은 닉네임·태그가 방금 저장됐다. saveSocial의 트랜잭션은 이미 롤백됐으니 새 태그로 다시 한다 (#137-S10)
				if (attempt == MAX_SAVE_ATTEMPTS) {
					throw e;
				}
			}
			catch (DuplicateEmailException | DuplicateSocialAccountException e) {
				// 동시에 온 같은 소셜 계정의 첫 로그인이면 먼저 저장된 회원으로 로그인한다
				// 그 계정이 없으면 다른 방법으로 같은 이메일이 먼저 가입한 것이므로 그대로 409
				return loadMemberPort.loadByProvider(profile.provider(), profile.providerUserId())
						.orElseThrow(() -> e);
			}
		}
	}

	// 구글이 새 refresh 토큰을 줬으면 암호화해 저장한다. 키가 없으면 저장하지 않는다 (#155-S28).
	// 보관 중 회원도 저장한다. 하드 삭제 때 가장 최근 토큰으로 끊어야 해서다
	private void storeRefreshToken(SocialProfile profile) {
		String token = profile.refreshToken();
		if (token == null || token.isBlank()) {
			return;
		}
		encryptSocialTokenPort.encrypt(token).ifPresent(encrypted -> saveSocialRefreshTokenPort
				.saveRefreshToken(profile.provider(), profile.providerUserId(), encrypted));
	}
}
