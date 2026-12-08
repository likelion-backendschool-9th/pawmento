package com.pawmento.community.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface CommentJpaRepository extends JpaRepository<CommentJpaEntity, Long> {

	// 댓글 목록·집계·수정 조회에 같은 글 공개 조건을 적용한다
	String VISIBLE_COMMENTS = """
			 from CommentJpaEntity c
			 where c.deletedAt is null
			   and exists (select p.id from PostJpaEntity p
			               where p.id = c.postId and p.deletedAt is null and p.hiddenAt is null)
			""";

	@Query("select c" + VISIBLE_COMMENTS + " and c.postId = :postId and c.id = :commentId")
	Optional<CommentJpaEntity> findVisibleComment(@Param("postId") Long postId, @Param("commentId") Long commentId);

	@Query("""
			select c from CommentJpaEntity c
			where c.postId = :postId and c.id = :commentId and c.deletedAt is null
				and exists (select p.id from PostJpaEntity p
					where p.id = c.postId and p.deletedAt is null and (p.hiddenAt is null or c.authorId = :memberId))
			""")
	Optional<CommentJpaEntity> findCommentForDeletion(@Param("postId") Long postId, @Param("commentId") Long commentId,
			@Param("memberId") Long memberId);

	@Query("select c" + VISIBLE_COMMENTS + """
			 and c.postId = :postId and c.id > :afterId
			 order by c.id asc
			""")
	List<CommentJpaEntity> findCommentPage(@Param("postId") Long postId, @Param("afterId") long afterId, Limit limit);

	@Query("select c.postId as postId, count(c) as commentCount" + VISIBLE_COMMENTS + """
			 and c.postId in :postIds
			 group by c.postId
			""")
	List<CommentCountRow> countByPostIds(@Param("postIds") Collection<Long> postIds);

	@Modifying
	@Query("delete from CommentJpaEntity c where c.authorId = :authorId")
	void deleteRowsByAuthorId(@Param("authorId") Long authorId);

	@Modifying
	@Query("delete from CommentJpaEntity c where c.postId = :postId")
	void deleteRowsByPostId(@Param("postId") Long postId);

	interface CommentCountRow {

		Long getPostId();

		long getCommentCount();

	}

}
