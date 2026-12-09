package com.pawmento.community.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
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

	String SELECT_REACTED_POST = "select p.*, r.id as reaction_id from ";
	String REACTED_POST_PAGE = """
			join posts p on p.id = r.post_id
			where r.member_id = :memberId and r.id <= :maxId
			  and p.deleted_at is null and p.hidden_at is null
			order by r.id desc
			limit :limit
			""";

	@NativeQuery(value = SELECT_REACTED_POST + "post_likes r\n" + REACTED_POST_PAGE,
			sqlResultSetMapping = PostJpaEntity.REACTED_POST_ROW)
	List<Object[]> findLikedPage(@Param("memberId") Long memberId, @Param("maxId") long maxId,
			@Param("limit") int limit);

	@NativeQuery(value = SELECT_REACTED_POST + "post_bookmarks r\n" + REACTED_POST_PAGE,
			sqlResultSetMapping = PostJpaEntity.REACTED_POST_ROW)
	List<Object[]> findBookmarkedPage(@Param("memberId") Long memberId, @Param("maxId") long maxId,
			@Param("limit") int limit);

	// 작성자별 페이지와 전체 개수에 같은 조건을 적용한다
	String AUTHOR_POSTS = """
			 from PostJpaEntity p
			 where p.authorId = :authorId and p.deletedAt is null
			   and (:includeHidden = true or p.hiddenAt is null)
			   and (:withImage is null
			     or (:withImage = true and exists (select a.id from PostAttachmentJpaEntity a where a.post.id = p.id))
			     or (:withImage = false and not exists (select a.id from PostAttachmentJpaEntity a where a.post.id = p.id)))
			""";

	@Query("select p" + AUTHOR_POSTS + """
			 and p.id < :before
			 order by p.id desc
			""")
	List<PostJpaEntity> findPageByAuthor(@Param("authorId") Long authorId, @Param("includeHidden") boolean includeHidden,
			@Param("withImage") Boolean withImage, @Param("before") Long before, Limit limit);

	@Query("select count(p)" + AUTHOR_POSTS)
	long countByAuthor(@Param("authorId") Long authorId, @Param("includeHidden") boolean includeHidden,
			@Param("withImage") Boolean withImage);

	@Query("""
			select new com.pawmento.community.application.port.out.LoadPostStatesPort$PostStateRow(
				p.id, p.deletedAt, p.hiddenAt, p.version)
			from PostJpaEntity p where p.id in :ids
			""")
	List<PostStateRow> findStateRowsByIdIn(Collection<Long> ids);

	// #155-S34 하드 삭제. 이미 지운 글도 고른다
	@Query("select p.id from PostJpaEntity p where p.authorId = :authorId order by p.id")
	List<Long> findIdsByAuthorId(@Param("authorId") Long authorId);

	// 열람 등록과 하드 삭제가 엔티티를 읽기 전에 같은 글 행을 잠근다. 행이 없으면 비어 있다
	@Query(value = "select id from posts where id = :id for update", nativeQuery = true)
	Optional<Long> lockByIdForUpdate(@Param("id") Long id);

	// 댓글과 좋아요·북마크의 공유 잠금은 글 숨김·파기와 순서대로 처리된다
	@Query(value = "select id from posts where id = :id for share", nativeQuery = true)
	Optional<Long> lockForInteraction(@Param("id") Long id);

	@Modifying
	@Query("delete from PostJpaEntity p where p.id = :id")
	int deleteRow(@Param("id") Long id);

}
