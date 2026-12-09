package com.pawmento.member.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface FeedProfileJpaRepository extends JpaRepository<FeedProfileJpaEntity, Long> {

	@Query("select count(p) from FeedProfileJpaEntity p where p.avatarAssetId = :assetId or p.coverAssetId = :assetId")
	long countByAssetId(@Param("assetId") Long assetId);
}
