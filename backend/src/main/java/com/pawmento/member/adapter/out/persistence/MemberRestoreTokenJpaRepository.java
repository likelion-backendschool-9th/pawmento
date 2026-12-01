package com.pawmento.member.adapter.out.persistence;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface MemberRestoreTokenJpaRepository extends JpaRepository<MemberRestoreTokenJpaEntity, Long> {
	Optional<MemberRestoreTokenJpaEntity> findByTokenHash(String tokenHash);

	// 먼저 지운 요청만 1을 받는다. 이미 지워졌으면 0이다
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("delete from MemberRestoreTokenJpaEntity t where t.id = :id")
	int deleteOne(@Param("id") Long id);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("delete from MemberRestoreTokenJpaEntity t where t.memberId = :memberId")
	int deleteAllByMember(@Param("memberId") Long memberId);
}
