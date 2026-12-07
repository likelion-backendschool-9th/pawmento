package com.pawmento.member.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.member.domain.AuthProvider;

interface SocialAccountJpaRepository extends JpaRepository<SocialAccountJpaEntity,Long> {
    Optional<SocialAccountJpaEntity> findByProviderAndProviderUserId(AuthProvider provider, String providerUserId);

    // #155-S28 그 소셜 계정의 refresh 토큰만 바꾼다
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SocialAccountJpaEntity s set s.encryptedRefreshToken = :token "
            + "where s.provider = :provider and s.providerUserId = :providerUserId")
    int updateRefreshToken(@Param("provider") AuthProvider provider, @Param("providerUserId") String providerUserId,
            @Param("token") String token);

    // #109-S5 연결한 순서. 같은 시각이면 먼저 저장한 것부터
    List<SocialAccountJpaEntity> findByMemberIdOrderByLinkedAtAscIdAsc(Long memberId);

    // #109-S8 이 회원에 같은 제공자의 계정이 이미 있는지
    boolean existsByMemberIdAndProvider(Long memberId, AuthProvider provider);

    // #109-R5 그 회원의 그 제공자 계정을 뗀다
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from SocialAccountJpaEntity s where s.memberId = :memberId and s.provider = :provider")
    int deleteByMemberAndProvider(@Param("memberId") Long memberId, @Param("provider") AuthProvider provider);
}
