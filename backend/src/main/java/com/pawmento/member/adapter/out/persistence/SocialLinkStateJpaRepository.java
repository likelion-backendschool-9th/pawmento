package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SocialLinkStateJpaRepository extends JpaRepository<SocialLinkStateJpaEntity, Long> {

	// 같은 브라우저가 전에 시작한 연결을 무효로 한다 (#109-S21)
	@Modifying
	@Query("delete from SocialLinkStateJpaEntity s where s.browserHash = :browserHash")
	int deleteByBrowser(@Param("browserHash") String browserHash);

	// 그 회원의 만료된 연결 요청을 치운다
	@Modifying
	@Query("delete from SocialLinkStateJpaEntity s where s.memberId = :memberId and s.expiresAt <= :now")
	int deleteExpired(@Param("memberId") Long memberId, @Param("now") Instant now);
}
