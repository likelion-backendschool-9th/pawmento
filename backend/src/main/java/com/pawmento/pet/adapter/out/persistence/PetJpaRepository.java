package com.pawmento.pet.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.pet.domain.PetMode;

public interface PetJpaRepository extends JpaRepository<PetJpaEntity, Long> {

	List<PetJpaEntity> findByOwnerMemberIdOrderByIdAsc(Long ownerMemberId);

	boolean existsByOwnerMemberIdAndTag(Long ownerMemberId, String tag);

	boolean existsByProfilePhotoAssetId(Long assetId);

	long countByProfilePhotoAssetId(Long assetId);

	boolean existsByIdAndProfilePhotoAssetId(Long petId, Long assetId);

	// 값만 고르는 조회라 영속성 컨텍스트의 엔티티가 아니라 DB의 커밋된 값을 돌려준다
	@Query("select p.mode from PetJpaEntity p where p.id = :petId")
	Optional<PetMode> findModeById(@Param("petId") Long petId);

}
