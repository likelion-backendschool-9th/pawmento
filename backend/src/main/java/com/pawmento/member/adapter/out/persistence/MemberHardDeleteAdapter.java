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
	public void hardDelete(Long memberId) {
		entityManager.createQuery("delete from MemberRestoreTokenJpaEntity t where t.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		entityManager.createQuery("delete from SocialAccountJpaEntity s where s.memberId = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
		entityManager.createQuery("delete from MemberJpaEntity m where m.id = :memberId")
			.setParameter("memberId", memberId)
			.executeUpdate();
	}
}
