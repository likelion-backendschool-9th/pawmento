package com.pawmento.member.adapter.out.persistence;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.member.domain.MemberStatus;

interface FeedProfileJpaRepository extends JpaRepository<FeedProfileJpaEntity, Long> {

	@Query("""
			select p from FeedProfileJpaEntity p join p.member m
			where p.memberId in :memberIds and p.avatarAssetId is not null and m.status <> :withdrawn
			""")
	List<FeedProfileJpaEntity> findVisibleAvatars(@Param("memberIds") Collection<Long> memberIds,
			@Param("withdrawn") MemberStatus withdrawn);

	@Query("select count(p) from FeedProfileJpaEntity p where p.avatarAssetId = :assetId or p.coverAssetId = :assetId")
	long countByAssetId(@Param("assetId") Long assetId);
}
