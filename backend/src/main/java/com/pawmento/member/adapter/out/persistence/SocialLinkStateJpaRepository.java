package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.member.domain.AuthProvider;

interface SocialLinkStateJpaRepository extends JpaRepository<SocialLinkStateJpaEntity, Long> {

	// 같은 브라우저가 전에 시작한 연결을 무효로 한다 (#109-S21)
	@Modifying
	@Query("delete from SocialLinkStateJpaEntity s where s.browserHash = :browserHash")
	int deleteByBrowser(@Param("browserHash") String browserHash);

	// 만료된 연결 요청을 회원과 상관없이 치운다. 시작만 하고 오지 않은 회원의 행이 남지 않게 한다 (#868 리뷰)
	@Modifying
	@Query("delete from SocialLinkStateJpaEntity s where s.expiresAt <= :now")
	int deleteExpired(@Param("now") Instant now);

	// #109-R4 조회와 삭제를 나누지 않는다. 같은 state로 동시에 와도 DB가 한 요청만 행을 지운다
	@Modifying
	@Query("""
			delete from SocialLinkStateJpaEntity s
			where s.stateHash = :stateHash and s.browserHash = :browserHash and s.memberId = :memberId
			and s.provider = :provider and s.expiresAt > :now""")
	int consume(@Param("stateHash") String stateHash, @Param("browserHash") String browserHash,
			@Param("memberId") Long memberId, @Param("provider") AuthProvider provider, @Param("now") Instant now);
}
