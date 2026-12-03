package com.pawmento.community.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.community.application.port.out.LoadPostStatesPort.PostDeletion;

import jakarta.persistence.LockModeType;

interface PostJpaRepository extends JpaRepository<PostJpaEntity, Long> {

	Optional<PostJpaEntity> findByIdAndDeletedAtIsNull(Long id);

	// 신고 접수용. 공유 잠금(for share)으로 읽어 하드 삭제가 신고 저장을 기다리게 한다 (#155-S29, #559 리뷰)
	@Lock(LockModeType.PESSIMISTIC_READ)
	@Query("select p from PostJpaEntity p where p.id = :id and p.deletedAt is null")
	Optional<PostJpaEntity> findForShare(@Param("id") Long id);

	List<PostJpaEntity> findByCategoryIdAndDeletedAtIsNullOrderByIdDesc(Long categoryId, Limit limit);

	List<PostJpaEntity> findByCategoryIdAndDeletedAtIsNullAndIdLessThanOrderByIdDesc(Long categoryId, Long cursor,
			Limit limit);

	// #361-S3 작성자별 목록. 카테고리와 상관없이 최신순(id 내림차순)이다
	List<PostJpaEntity> findByAuthorIdAndDeletedAtIsNullOrderByIdDesc(Long authorId, Limit limit);

	List<PostJpaEntity> findByAuthorIdAndDeletedAtIsNullAndIdLessThanOrderByIdDesc(Long authorId, Long cursor,
			Limit limit);

	// #361-S3 내 피드의 게시물 수. 지운 글은 세지 않는다
	long countByAuthorIdAndDeletedAtIsNull(Long authorId);

	// 지운 글도 고른다. 본문은 읽지 않는다
	@Query("select new com.pawmento.community.application.port.out.LoadPostStatesPort$PostDeletion(p.id, p.deletedAt)"
			+ " from PostJpaEntity p where p.id in :ids")
	List<PostDeletion> findDeletionsByIdIn(Collection<Long> ids);

	// #155-S34 하드 삭제. 이미 지운 글도 고른다
	@Query("select p.id from PostJpaEntity p where p.authorId = :authorId order by p.id")
	List<Long> findIdsByAuthorId(@Param("authorId") Long authorId);

	// #155-S34 엔티티로 읽지 않고 글 행만 잠근다. 행이 없으면 비어 있다
	@Query(value = "select id from posts where id = :id for update", nativeQuery = true)
	Optional<Long> lockForPurge(@Param("id") Long id);

	@Modifying
	@Query("delete from PostJpaEntity p where p.id = :id")
	int deleteRow(@Param("id") Long id);

}
