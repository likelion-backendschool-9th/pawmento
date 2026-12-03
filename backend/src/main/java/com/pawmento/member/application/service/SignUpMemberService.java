package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.ConsentOutdatedException;
import com.pawmento.member.application.exception.DuplicateEmailException;
import com.pawmento.member.application.exception.DuplicateMemberTagException;
import com.pawmento.member.application.exception.EmailVerificationRequiredException;
import com.pawmento.member.application.port.out.UseEmailVerificationTokenPort;
import com.pawmento.member.domain.VerificationPurpose;
import com.pawmento.member.application.port.in.MemberResult;
import com.pawmento.member.application.port.in.SignUpMemberCommand;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.member.application.port.out.ExistsMemberPort;
import com.pawmento.member.application.port.out.HashPasswordPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.application.port.in.SignUpConsent;
import com.pawmento.member.application.port.out.RecordConsentPort;
import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.ConsentPolicy;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SignUpMemberService implements SignUpMemberUseCase {
	private static final int MAX_SAVE_ATTEMPTS = 3;

	private final ExistsMemberPort existsMemberPort;
	private final SaveMemberPort saveMemberPort;
	private final HashPasswordPort passwordHasher;
	private final Clock clock;
	private final MemberTagGenerator tagGenerator;
	private final TransactionTemplate transaction;
	private final UseEmailVerificationTokenPort useVerificationTokenPort;
	private final VerificationCodes codes;
	private final RecordConsentPort recordConsentPort;

	// 태그 충돌은 실패한 트랜잭션 안에서 다시 시도할 수 없어, 메서드에는 트랜잭션을 걸지 않는다.
	// 한 번의 시도를 새 트랜잭션으로 실행하고, 지면 그 시도만 롤백한 뒤 처음부터 다시 한다 (#137-S10)
	@Override
	@Transactional(propagation = Propagation.NEVER)
	public MemberResult signUp(SignUpMemberCommand command) {
		String nickname = Member.requireNickname(command.nickname());
		String email = Member.normalizeEmail(command.email());
		if (existsMemberPort.existsByEmail(email)) {
			throw EmailConflicts.of(existsMemberPort, email);
		}
		// #279-S9 토큰이 없으면 비밀번호 해시나 DB 연결 전에 거절한다
		String token = command.verificationToken();
		if (token == null || token.isBlank()) {
			throw new EmailVerificationRequiredException();
		}
		String tokenHash = codes.hash(token);
		// #506-S3·S4 동의를 보냈으면 해시·DB 전에 확인한다. 보내지 않았으면 기존 회원처럼 동의 버전 없이 가입한다
		SignUpConsent consent = command.consent();
		// 옛 버전이면 항목 이름·구성이 달라졌을 수 있어, 이름 해석(400)과 누락(400)보다 먼저 409로 다시 보게 한다
		if (consent != null && consent.version() != null && !ConsentPolicy.isCurrent(consent.version())) {
			throw new ConsentOutdatedException();
		}
		Set<ConsentItem> agreed = consent == null ? null : ConsentPolicy.parseItems(consent.agreed());
		if (consent != null) {
			ConsentPolicy.requireAgreement(consent.version(), agreed);
		}
		// BCrypt는 느려서 한 번만 하고, DB 연결을 잡기 전에 끝낸다
		String passwordHash = passwordHasher.hash(command.rawPassword());
		for (int attempt = 1; ; attempt++) {
			try {
				return transaction.execute(
						status -> signUpOnce(command.email(), passwordHash, nickname, tokenHash, agreed));
			}
			catch (DuplicateMemberTagException e) {
				if (attempt == MAX_SAVE_ATTEMPTS) {
					throw e;
				}
			}
		}
	}

	private MemberResult signUpOnce(String email, String passwordHash, String nickname, String tokenHash,
			Set<ConsentItem> agreed) {
		String normalized = Member.normalizeEmail(email);
		if (existsMemberPort.existsByEmail(normalized)) {
			throw EmailConflicts.of(existsMemberPort, normalized);
		}
		Instant now = Instant.now(clock);
		// #279-S8~S10 가입과 같은 트랜잭션에서 토큰을 쓴다. 이 시도가 롤백되면(태그 충돌 등) 토큰도 되살아난다
		if (!useVerificationTokenPort.use(normalized, VerificationPurpose.SIGNUP, tokenHash, now)) {
			throw new EmailVerificationRequiredException();
		}
		Member member = Member.register(email, passwordHash, nickname, tagGenerator.next(nickname), now);
		// #506-S3 동의 없이 가입하면 동의 버전을 비워 둔다(기존 회원과 같음). 0(동의 대기)으로 두면 막기 전에
		// 기록을 만든 회원이 "동의하지 않음"으로 함께 지워질 수 있다 (#519 리뷰)
		if (agreed != null) {
			member.agreeConsent(ConsentPolicy.VERSION);
			// #506-S2 위치정보는 선택이라 체크했을 때만 적는다
			if (agreed.contains(ConsentItem.LOCATION)) {
				member.agreeLocationConsent(ConsentPolicy.itemVersion(ConsentItem.LOCATION));
			}
		}
		Member saved = saveMemberPort.save(member);
		// #506-S2 동의 이력은 회원과 같은 트랜잭션에 쌓는다. 회원 id가 필요해 저장 뒤에 적는다
		if (agreed != null) {
			recordConsentPort.record(saved.getId(), agreed, now);
		}
		return MemberResult.from(saved);
	}
}
