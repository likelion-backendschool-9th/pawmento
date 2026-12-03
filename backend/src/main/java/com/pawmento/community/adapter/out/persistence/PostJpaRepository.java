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

	// 작성자의 수정이 끼어들어도 본문·버전·첨부는 같은 SQL 문장에서 읽는다
	@Query("""
			select p.id as postId, p.authorId as authorId, p.title as title, p.body as body,
				c.code as categoryCode, p.version as version, a.assetId as assetId
			from PostJpaEntity p
			left join PostCategoryJpaEntity c on c.id = p.categoryId
			left join PostAttachmentJpaEntity a on a.post.id = p.id
			where p.id = :postId and p.deletedAt is null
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

}
