package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

interface MemberSuspensionJpaRepository extends JpaRepository<MemberSuspensionJpaEntity, Long> {

	// 지금 정지는 회원마다 하나다(정지 저장이 회원 행을 잠그고 확인한다). 혹시 여럿이면 가장 최근 것을 쓴다
	@Query("""
			select s from MemberSuspensionJpaEntity s
			where s.memberId = :memberId and s.liftedAt is null and s.endsAt > :now
			order by s.id desc
			""")
	List<MemberSuspensionJpaEntity> findActive(@Param("memberId") Long memberId, @Param("now") Instant now, Limit limit);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from MemberSuspensionJpaEntity s where s.id = :id")
	Optional<MemberSuspensionJpaEntity> findForUpdate(@Param("id") Long id);

	List<MemberSuspensionJpaEntity> findByMemberIdOrderByIdDesc(Long memberId, Limit limit);
}
