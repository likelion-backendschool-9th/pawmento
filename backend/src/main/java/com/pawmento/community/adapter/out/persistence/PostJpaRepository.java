package com.pawmento.community.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.pawmento.community.application.port.out.LoadPostStatesPort.PostDeletion;

interface PostJpaRepository extends JpaRepository<PostJpaEntity, Long> {

	Optional<PostJpaEntity> findByIdAndDeletedAtIsNull(Long id);

	List<PostJpaEntity> findByCategoryIdAndDeletedAtIsNullOrderByIdDesc(Long categoryId, Limit limit);

	List<PostJpaEntity> findByCategoryIdAndDeletedAtIsNullAndIdLessThanOrderByIdDesc(Long categoryId, Long cursor,
			Limit limit);

	// 지운 글도 고른다. 본문은 읽지 않는다
	@Query("select new com.pawmento.community.application.port.out.LoadPostStatesPort$PostDeletion(p.id, p.deletedAt)"
			+ " from PostJpaEntity p where p.id in :ids")
	List<PostDeletion> findDeletionsByIdIn(Collection<Long> ids);

}
