package com.pawmento.community.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.community.application.port.out.LoadPostStatesPort.PostStateRow;

interface PostJpaRepository extends JpaRepository<PostJpaEntity, Long> {

	Optional<PostJpaEntity> findByIdAndDeletedAtIsNull(Long id);

	// 첨부가 없는 글도 글 id가 있는 한 행으로 구분한다.
	@Query("""
			select p.id as postId, a.assetId as assetId
			from PostJpaEntity p
			left join PostAttachmentJpaEntity a on a.post.id = p.id
			where p.id = :postId and p.deletedAt is null and p.hiddenAt is null
			""")
	List<ReportAttachmentRow> findReportAttachmentRows(Long postId);

	interface ReportAttachmentRow {
		Long getAssetId();
	}

	// 작성자의 수정이 끼어들어도 본문·버전·첨부는 같은 SQL 문장에서 읽는다
	@Query("""
			select p.id as postId, p.authorId as authorId, p.title as title, p.body as body,
				c.code as categoryCode, p.version as version, a.assetId as assetId
			from PostJpaEntity p
			left join PostCategoryJpaEntity c on c.id = p.categoryId
			left join PostAttachmentJpaEntity a on a.post.id = p.id
			where p.id = :postId and p.deletedAt is null and p.hiddenAt is null
			order by a.sortOrder
			""")
	List<ReportSnapshotRow> findSnapshotRows(Long postId);

	interface ReportSnapshotRow {
		Long getPostId();
		Long getAuthorId();
		String getTitle();
		String getBody();
		String getCategoryCode();
		Long getVersion();
		Long getAssetId();
	}

	List<PostJpaEntity> findByCategoryIdAndDeletedAtIsNullAndHiddenAtIsNullOrderByIdDesc(Long categoryId, Limit limit);

	List<PostJpaEntity> findByCategoryIdAndDeletedAtIsNullAndHiddenAtIsNullAndIdLessThanOrderByIdDesc(Long categoryId,
			Long cursor, Limit limit);

	// #361-S3 작성자별 목록. 카테고리와 상관없이 최신순(id 내림차순)이다
	List<PostJpaEntity> findByAuthorIdAndDeletedAtIsNullOrderByIdDesc(Long authorId, Limit limit);

	List<PostJpaEntity> findByAuthorIdAndDeletedAtIsNullAndIdLessThanOrderByIdDesc(Long authorId, Long cursor,
			Limit limit);

	// #361-S3 내 피드의 게시물 수. 지운 글은 세지 않는다
	long countByAuthorIdAndDeletedAtIsNull(Long authorId);

	// #361-S15 첨부가 있는 글만. 첫 페이지는 before에 Long.MAX_VALUE를 넣어 같은 쿼리로 고른다
	@Query("""
			select p from PostJpaEntity p
			where p.authorId = :authorId and p.deletedAt is null and p.id < :before
				and exists (select a.id from PostAttachmentJpaEntity a where a.post.id = p.id)
			order by p.id desc
			""")
	List<PostJpaEntity> findWithImageByAuthor(@Param("authorId") Long authorId, @Param("before") Long before,
			Limit limit);

	// #361-S15 첨부가 없는 글만
	@Query("""
			select p from PostJpaEntity p
			where p.authorId = :authorId and p.deletedAt is null and p.id < :before
				and not exists (select a.id from PostAttachmentJpaEntity a where a.post.id = p.id)
			order by p.id desc
			""")
	List<PostJpaEntity> findWithoutImageByAuthor(@Param("authorId") Long authorId, @Param("before") Long before,
			Limit limit);

	@Query("""
			select count(p) from PostJpaEntity p
			where p.authorId = :authorId and p.deletedAt is null
				and exists (select a.id from PostAttachmentJpaEntity a where a.post.id = p.id)
			""")
	long countWithImageByAuthor(@Param("authorId") Long authorId);

	@Query("""
			select count(p) from PostJpaEntity p
			where p.authorId = :authorId and p.deletedAt is null
				and not exists (select a.id from PostAttachmentJpaEntity a where a.post.id = p.id)
			""")
	long countWithoutImageByAuthor(@Param("authorId") Long authorId);

	@Query("""
			select new com.pawmento.community.application.port.out.LoadPostStatesPort$PostStateRow(
				p.id, p.deletedAt, p.hiddenAt, p.version)
			from PostJpaEntity p where p.id in :ids
			""")
	List<PostStateRow> findStateRowsByIdIn(Collection<Long> ids);

	// #155-S34 하드 삭제. 이미 지운 글도 고른다
	@Query("select p.id from PostJpaEntity p where p.authorId = :authorId order by p.id")
	List<Long> findIdsByAuthorId(@Param("authorId") Long authorId);

	// #155-S34 엔티티로 읽지 않고 글 행만 잠근다. 행이 없으면 비어 있다
	@Query(value = "select id from posts where id = :id for update", nativeQuery = true)
	Optional<Long> lockForPurge(@Param("id") Long id);

	// #365-S15 공유 잠금은 댓글 등록끼리 기다리지 않게 하고, 파기의 배타 잠금과는 순서대로 처리된다
	@Query(value = "select id from posts where id = :id for share", nativeQuery = true)
	Optional<Long> lockForCommentCreation(@Param("id") Long id);

	@Modifying
	@Query("delete from PostJpaEntity p where p.id = :id")
	int deleteRow(@Param("id") Long id);

}
