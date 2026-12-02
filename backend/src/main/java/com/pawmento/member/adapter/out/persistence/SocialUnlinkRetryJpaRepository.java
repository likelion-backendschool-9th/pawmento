package com.pawmento.member.adapter.out.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.member.domain.AuthProvider;

interface SocialUnlinkRetryJpaRepository extends JpaRepository<SocialUnlinkRetryJpaEntity, Long> {

	// 처리할 목록. 먼저 올라온 순서
	List<SocialUnlinkRetryJpaEntity> findAllByOrderByIdAsc();

	// 같은 제공자 계정으로 새 회원이 가입하면 예전 탈퇴의 끊기는 하지 않는다 (#155-S16)
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("delete from SocialUnlinkRetryJpaEntity r where r.provider = :provider and r.providerUserId = :providerUserId")
	int deleteByAccount(@Param("provider") AuthProvider provider, @Param("providerUserId") String providerUserId);

	// 실패 1회 기록
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("update SocialUnlinkRetryJpaEntity r set r.attempts = r.attempts + 1 where r.id = :id")
	int increaseAttempts(@Param("id") Long id);
}
