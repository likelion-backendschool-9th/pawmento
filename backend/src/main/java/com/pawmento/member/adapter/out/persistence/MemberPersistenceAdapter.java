package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.DuplicateEmailException;
import com.pawmento.member.application.exception.DuplicateMemberTagException;
import com.pawmento.member.application.exception.DuplicateSocialAccountException;
import com.pawmento.member.application.exception.SocialAccountAlreadyLinkedException;
import com.pawmento.member.application.port.out.ChangePasswordPort;
import com.pawmento.member.application.port.out.DeleteSocialAccountPort;
import com.pawmento.member.application.port.out.ExistsMemberPort;
import com.pawmento.member.application.port.out.LinkSocialAccountPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.LoadSignupCompletionsPort;
import com.pawmento.member.application.port.out.LoadSocialAccountsPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.application.port.out.SaveSocialRefreshTokenPort;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberStatus;
import com.pawmento.member.domain.SocialAccount;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class MemberPersistenceAdapter implements LoadMemberPort, SaveMemberPort, ExistsMemberPort, ChangePasswordPort,
		SaveSocialRefreshTokenPort, LoadSignupCompletionsPort, LoadSocialAccountsPort, LinkSocialAccountPort,
		DeleteSocialAccountPort {

	private final MemberJpaRepository jpaRepository;

	private final SocialAccountJpaRepository socialAccountRepository;

	private final SocialUnlinkRetryJpaRepository socialUnlinkRetryRepository;

	@Override
	public List<Instant> loadCompletedBetween(Instant from, Instant toExclusive) {
		return jpaRepository.findSignupCompletedAtBetween(from, toExclusive);
	}

	@Override
	public List<SocialAccount> loadByMember(Long memberId) {
		return socialAccountRepository.findByMemberIdOrderByLinkedAtAscIdAsc(memberId).stream()
				.map(SocialAccountJpaEntity::toDomain)
				.toList();
	}

	// #109-R4 같은 계정이 이 회원에 있으면 그대로 둔다(S9). 다른 회원에 있거나(S7) 이 회원에 같은 제공자의 다른 계정이 있으면(S8) 409.
	// 확인과 저장 사이에 다른 요청이 먼저 붙이면 유니크 제약이 막아 역시 409다(S11).
	// 새로 붙었으니 예전 탈퇴 회원의 같은 계정 연결 끊기 재시도는 지운다(소셜 가입과 같은 규칙, #155-S16)
	@Override
	@Transactional
	public void link(SocialAccount account) {
		Optional<SocialAccountJpaEntity> owner = socialAccountRepository
			.findByProviderAndProviderUserId(account.getProvider(), account.getProviderUserId());
		if (owner.isPresent()) {
			if (owner.get().getMemberId().equals(account.getMemberId())) {
				return;
			}
			throw new SocialAccountAlreadyLinkedException();
		}
		if (socialAccountRepository.existsByMemberIdAndProvider(account.getMemberId(), account.getProvider())) {
			throw new SocialAccountAlreadyLinkedException();
		}
		try {
			socialAccountRepository.saveAndFlush(SocialAccountJpaEntity.from(account));
		}
		catch (DataIntegrityViolationException e) {
			throw new SocialAccountAlreadyLinkedException();
		}
		socialUnlinkRetryRepository.deleteByAccount(account.getProvider(), account.getProviderUserId());
	}

	@Override
	public void delete(Long memberId, AuthProvider provider) {
		socialAccountRepository.deleteByMemberAndProvider(memberId, provider);
	}

	@Override
	public Member save(Member member) {
		try {
			// 유니크 제약 위반을 여기서 받도록 바로 flush한다
			return jpaRepository.saveAndFlush(MemberJpaEntity.from(member)).toDomain();
		}
		catch (DataIntegrityViolationException e) {
			throw translate(e);
		}
	}

	// 서비스에는 제공자 HTTP 호출이 있어 트랜잭션을 걸지 않으므로, 회원과 소셜 계정은 여기서 함께 묶는다.
	// 둘 중 하나라도 실패하면 둘 다 남지 않는다 (#109-S18)
	@Override
	@Transactional
	public Member saveSocial(Member member, AuthProvider provider, String providerUserId) {
		try {
			Member saved = jpaRepository.saveAndFlush(MemberJpaEntity.from(member)).toDomain();
			SocialAccount account = SocialAccount.link(saved.getId(), provider, providerUserId, saved.getCreatedAt());
			socialAccountRepository.saveAndFlush(SocialAccountJpaEntity.from(account));
			// 같은 제공자 계정으로 새 회원이 생겼으니 예전 탈퇴의 연결 끊기는 하지 않는다. 가입과 같은 트랜잭션이다 (#155-S16)
			socialUnlinkRetryRepository.deleteByAccount(provider, providerUserId);
			return saved;
		}
		catch (DataIntegrityViolationException e) {
			throw translate(e);
		}
	}

	@Override
	public Optional<Member> loadById(Long id) {
		return jpaRepository.findById(id).map(MemberJpaEntity::toDomain);
	}

	@Override
	public Optional<Member> loadByEmail(String email) {
		return jpaRepository.findByEmail(email).map(MemberJpaEntity::toDomain);
	}

	@Override
	public Optional<Member> loadByNicknameAndTag(String nickname, String tag) {
		return jpaRepository.findByNicknameAndTag(nickname, tag).map(MemberJpaEntity::toDomain);
	}

	@Override
	public boolean existsByEmail(String email) {
		return jpaRepository.existsByEmail(email);
	}

	@Override
	public boolean existsByNicknameAndTag(String nickname, String tag) {
		return jpaRepository.existsByNicknameAndTag(nickname, tag);
	}

	@Override
	public Optional<Member> loadForNicknameChange(Long memberId) {
		return jpaRepository.findForNicknameChange(memberId).map(MemberJpaEntity::toDomain);
	}

	@Override
	public Optional<Member> loadForWithdrawal(Long memberId) {
		return jpaRepository.findForWithdrawal(memberId).map(MemberJpaEntity::toDomain);
	}

	@Override
	public Optional<Member> loadForShare(Long memberId) {
		return jpaRepository.findForShare(memberId).map(MemberJpaEntity::toDomain);
	}

	@Override
	public Optional<Member> loadForRestore(Long memberId) {
		return jpaRepository.findForRestore(memberId).map(MemberJpaEntity::toDomain);
	}

	@Override
	public Optional<Member> loadForSuspension(Long memberId) {
		return jpaRepository.findForSuspension(memberId).map(MemberJpaEntity::toDomain);
	}

	@Override
	public Optional<Member> loadForConsent(Long memberId) {
		return jpaRepository.findForConsent(memberId).map(MemberJpaEntity::toDomain);
	}

	@Override
	public Optional<Member> loadForLoginMethodChange(Long memberId) {
		return jpaRepository.findForLoginMethodChange(memberId).map(MemberJpaEntity::toDomain);
	}

	// 소셜 계정을 먼저 찾고, 그 계정이 가리키는 회원을 읽는다
	@Override
	public Optional<Member> loadByProvider(AuthProvider provider, String providerUserId) {
		return socialAccountRepository.findByProviderAndProviderUserId(provider, providerUserId)
				.flatMap(account -> jpaRepository.findById(account.getMemberId()))
				.map(MemberJpaEntity::toDomain);
	}

	@Override
	public List<Member> loadAllByIds(Collection<Long> ids) {
		return jpaRepository.findAllById(ids).stream().map(MemberJpaEntity::toDomain).toList();
	}

	@Override
	public boolean changePassword(Long memberId, String passwordHash) {
		return jpaRepository.updatePasswordHash(memberId, passwordHash) == 1;
	}

	// 소셜 로그인 서비스에는 트랜잭션이 없어 여기서 연다
	@Override
	@Transactional
	public void saveRefreshToken(AuthProvider provider, String providerUserId, String encryptedToken) {
		socialAccountRepository.updateRefreshToken(provider, providerUserId, encryptedToken);
	}
	@Override
	public boolean existsWithdrawnByEmail(String email) {
		return jpaRepository.existsByEmailAndStatus(email, MemberStatus.WITHDRAWN);
	}

	// 중복 확인과 저장 사이에 같은 이메일이나 같은 소셜 계정의 가입이 끼어든 경우를 제약 이름으로 나눈다
	private RuntimeException translate(DataIntegrityViolationException e) {
		if (isViolation(e, MemberJpaEntity.EMAIL_UNIQUE_CONSTRAINT)) {
			return new DuplicateEmailException();
		}
		if (isViolation(e, SocialAccountJpaEntity.PROVIDER_USER_UNIQUE_CONSTRAINT)) {
			return new DuplicateSocialAccountException();
		}
		if (isViolation(e, MemberJpaEntity.NICKNAME_TAG_UNIQUE_CONSTRAINT)) {
			return new DuplicateMemberTagException();
		}
		return e;
	}

	private boolean isViolation(DataIntegrityViolationException e, String constraintName) {
		return e.getCause() instanceof ConstraintViolationException violation
				&& constraintName.equalsIgnoreCase(violation.getConstraintName());
	}
}
