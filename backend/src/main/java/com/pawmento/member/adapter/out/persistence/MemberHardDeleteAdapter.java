package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.pawmento.member.application.port.out.HardDeleteMemberPort;
import com.pawmento.member.application.port.out.LoadExpiredWithdrawalsPort;
import com.pawmento.member.application.port.out.LockMemberForHardDeletePort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

// 하드 삭제 전용 조회·삭제. 부르는 쪽(서비스)이 회원마다 트랜잭션을 연다 (#155-R6)
@Repository
class MemberHardDeleteAdapter implements LoadExpiredWithdrawalsPort, LockMemberForHardDeletePort, HardDeleteMemberPort {

	@PersistenceContext
	private EntityManager entityManager;

	@Override
	public List<Long> loadWithdrawnBefore(Instant cutoff) {
		return entityManager.createQuery("""
				select m.id from MemberJpaEntity m
				where m.status = :status and m.withdrawnAt <= :cutoff
				order by m.id
				""", Long.class)
			.setParameter("status", MemberStatus.WITHDRAWN)
			.setParameter("cutoff", cutoff)
			.getResultList();
	}

	@Override
	public Optional<Member> lockForHardDelete(Long memberId) {
		return Optional.ofNullable(entityManager.find(MemberJpaEntity.class, memberId, LockModeType.PESSIMISTIC_WRITE))
			.map(MemberJpaEntity::toDomain);
	}

	// 회원을 가리키는 외래 키가 있는 행부터 지운다
	@Override
	public void hardDelete(Long memberId, Instant now) {
		// 그 회원이 위치의 주인인 확인자료는 지운다. 그 회원에게 보여 준 확인자료는 위치 주인이 확인할 근거라
		// 줄을 남기고 받은 회원만 비운다 (#510-R4, #664 리뷰)
		entityManager.createQuery("delete from LocationUsageJpaEntity r where r.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		entityManager.createQuery("""
				update LocationUsageJpaEntity r set r.recipientMemberId = null
				where r.recipientMemberId = :memberId
				""")
			.setParameter("memberId", memberId)
			.executeUpdate();
		// 동의 이력은 회원과 함께 지운다 (#506 정한 것)
		entityManager.createQuery("delete from MemberConsentJpaEntity c where c.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		entityManager.createQuery("delete from MemberRestoreTokenJpaEntity t where t.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		queueUnlinks(memberId, now);
		entityManager.createQuery("delete from LegacyLocationRevocationReceiptJpaEntity r where r.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		// 문의 철회의 요청 ID별 기록은 작업을 가리키므로 작업보다 먼저 지운다 (#956-R6)
		entityManager.createQuery("delete from LocationRevocationRequestJpaEntity r where r.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		// 전체 철회 작업도 회원과 함께 지운다. 위치는 담겨 있지 않다 (#774)
		entityManager.createQuery("delete from LocationRevocationJpaEntity r where r.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		// 정지 이력도 회원과 함께 지운다 (#1017-S6)
		entityManager.createQuery("delete from MemberSuspensionJpaEntity s where s.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		// 소셜 연결 요청 확인값도 회원을 외래 키로 가리켜, 지우지 않으면 회원 삭제가 막힌다 (#109)
		entityManager.createQuery("delete from SocialLinkStateJpaEntity s where s.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		entityManager.createQuery("delete from SocialAccountJpaEntity s where s.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		// 인증 기록은 회원 id가 아니라 이메일로 남으므로 회원 행을 지우기 전에 그 이메일로 지운다 (계획 6절 5번)
		entityManager.createQuery("""
				delete from EmailVerificationJpaEntity v
				where v.email = (select m.email from MemberJpaEntity m where m.id = :memberId)
				""")
			.setParameter("memberId", memberId)
			.executeUpdate();
		entityManager.createQuery("delete from MemberJpaEntity m where m.id = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
	}

	// 소셜 계정을 지우기 전에 연결 끊기 대상으로 옮겨 적는다. 끊기는 커밋 뒤에 한다 (#155-S14)
	// 같은 제공자 계정의 예전 행이 남아 있으면 이번 행으로 바꾼다
	private void queueUnlinks(Long memberId, Instant now) {
		List<SocialAccountJpaEntity> accounts = entityManager.createQuery("""
				select s from SocialAccountJpaEntity s
				where s.memberId = :memberId
				order by s.id
				""", SocialAccountJpaEntity.class)
			.setParameter("memberId", memberId)
			.getResultList();
		for (SocialAccountJpaEntity account : accounts) {
			entityManager.createQuery("""
					delete from SocialUnlinkRetryJpaEntity r
					where r.provider = :provider and r.providerUserId = :providerUserId
					""")
				.setParameter("provider", account.getProvider())
				.setParameter("providerUserId", account.getProviderUserId())
				.executeUpdate();
			entityManager.persist(SocialUnlinkRetryJpaEntity.of(account.getProvider(), account.getProviderUserId(),
					account.getEncryptedRefreshToken(), now));
		}
	}
}
