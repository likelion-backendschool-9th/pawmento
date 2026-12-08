package com.pawmento.community.adapter.out.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface PostAttachmentJpaRepository extends JpaRepository<PostAttachmentJpaEntity, Long> {

	@Query("select a.assetId from PostAttachmentJpaEntity a where a.post.id = :postId order by a.sortOrder")
	List<Long> findIds(Long postId);

	@Query("select a.post.id as postId, a.assetId as assetId from PostAttachmentJpaEntity a"
			+ " where a.post.id in :postIds and a.sortOrder = 0")
	List<FirstAttachment> findFirst(List<Long> postIds);

	interface FirstAttachment {
		Long getPostId();
		Long getAssetId();
	}

	boolean existsByPost_IdAndPost_DeletedAtIsNullAndPost_HiddenAtIsNullAndAssetId(Long postId, Long assetId);

	boolean existsByAssetId(Long assetId);

	long countByAssetId(Long assetId);

	@Modifying
	@Query("delete from PostAttachmentJpaEntity a where a.post.id = :postId")
	void deleteForPost(Long postId);
}
