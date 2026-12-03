package com.pawmento.community.adapter.out.persistence;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

import com.pawmento.community.application.exception.PostConcurrentModificationException;
import com.pawmento.community.application.port.in.PostForReportResult;
import com.pawmento.community.application.port.out.LoadPostCategoryPort;
import com.pawmento.community.application.port.out.LoadPostForReportPort;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.LoadPostStatesPort;
import com.pawmento.community.application.port.out.PostPurgePort;
import com.pawmento.community.application.port.out.SavePostPort;
import com.pawmento.community.application.port.out.UpdatePostPort;
import com.pawmento.community.domain.Post;
import com.pawmento.community.domain.PostCategory;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PostPersistenceAdapter implements SavePostPort, UpdatePostPort, LoadPostPort, LoadPostCategoryPort,
		LoadPostStatesPort, LoadPostForReportPort, PostPurgePort {

	private final PostJpaRepository postJpaRepository;
	private final PostCategoryJpaRepository postCategoryJpaRepository;
	private final Clock clock;

	@Override
	public Long save(Post post) {
		return postJpaRepository.save(PostJpaEntity.create(post, now())).getId();
	}

	@Override
	public Post update(Post post) {
		try {
			PostJpaEntity saved = postJpaRepository.save(PostJpaEntity.changed(post, now()));
			// flush해야 @Version 충돌이 커밋 때가 아니라 여기서 난다
			postJpaRepository.flush();
			return saved.toDomain(post.getCategory());
		}
		catch (OptimisticLockingFailureException e) {
			// 읽은 뒤 다른 요청이 먼저 고치거나 지웠다. 지운 글이 오래된 수정으로 되살아나지 않게 거절한다
			throw new PostConcurrentModificationException(e);
		}
	}

	@Override
	public Optional<Post> findById(Long postId) {
		return postJpaRepository.findByIdAndDeletedAtIsNull(postId).map(this::toDomain);
	}

	// 신고 접수의 첫 읽기다. 글 행을 먼저 공유 잠금으로 잡아, 접수가 끝날 때까지 하드 삭제가 이 글을 지우지 못하게 한다.
	// 그러면 하드 삭제가 신고 보관본을 비울 때 이 신고도 보인다 (#155-S29, #559 리뷰).
	// 하드 삭제처럼 글 행 → 사진 순서로 잠그도록 첨부 사진 잠금(lockShared)보다 먼저 부른다
	@Override
	public Optional<List<Long>> findAttachmentIdsForReport(Long postId) {
		if (postJpaRepository.lockForShare(postId).isEmpty()) {
			return Optional.empty();
		}
		var rows = postJpaRepository.findReportAttachmentRows(postId);
		if (rows.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(rows.stream()
			.map(PostJpaRepository.ReportAttachmentRow::getAssetId)
			.filter(Objects::nonNull)
			.toList());
	}

	@Override
	public Optional<PostForReportResult> findForReport(Long postId) {
		var rows = postJpaRepository.findSnapshotRows(postId);
		if (rows.isEmpty()) {
			return Optional.empty();
		}
		var first = rows.getFirst();
		List<Long> attachmentIds = rows.stream()
			.map(PostJpaRepository.ReportSnapshotRow::getAssetId)
			.filter(Objects::nonNull)
			.toList();
		return Optional.of(new PostForReportResult(first.getPostId(), first.getAuthorId(), first.getTitle(),
				first.getBody(), first.getCategoryCode(), first.getVersion(), attachmentIds));
	}

	@Override
	public List<Post> findPage(Long categoryId, Long cursor, int limit) {
		PostCategory category = requireCategory(categoryId);
		List<PostJpaEntity> found = cursor == null
				? postJpaRepository.findByCategoryIdAndDeletedAtIsNullOrderByIdDesc(categoryId, Limit.of(limit))
				: postJpaRepository.findByCategoryIdAndDeletedAtIsNullAndIdLessThanOrderByIdDesc(categoryId, cursor,
						Limit.of(limit));
		return found.stream().map(entity -> entity.toDomain(category)).toList();
	}

	@Override
	public List<Post> findPageByAuthor(Long authorId, Long cursor, int limit) {
		List<PostJpaEntity> found = cursor == null
				? postJpaRepository.findByAuthorIdAndDeletedAtIsNullOrderByIdDesc(authorId, Limit.of(limit))
				: postJpaRepository.findByAuthorIdAndDeletedAtIsNullAndIdLessThanOrderByIdDesc(authorId, cursor,
						Limit.of(limit));
		// 카테고리가 섞여 있어 글마다 읽지 않고, 쓰인 카테고리를 한 번에 읽어 붙인다
		Map<Long, PostCategory> categories = postCategoryJpaRepository
			.findAllById(found.stream().map(PostJpaEntity::getCategoryId).collect(Collectors.toSet()))
			.stream()
			.collect(Collectors.toMap(PostCategoryJpaEntity::getId, PostCategoryJpaEntity::toDomain));
		return found.stream().map(entity -> entity.toDomain(categories.get(entity.getCategoryId()))).toList();
	}

	@Override
	public long countByAuthor(Long authorId) {
		return postJpaRepository.countByAuthorIdAndDeletedAtIsNull(authorId);
	}

	@Override
	public List<PostDeletion> findDeletions(Set<Long> postIds) {
		return postJpaRepository.findDeletionsByIdIn(postIds);
	}

	@Override
	public Optional<PostCategory> findByCode(String code) {
		return postCategoryJpaRepository.findByCode(code).map(PostCategoryJpaEntity::toDomain);
	}

	@Override
	public List<PostCategory> findAllActive() {
		return postCategoryJpaRepository.findByActiveTrueOrderBySortOrderAscIdAsc()
			.stream()
			.map(PostCategoryJpaEntity::toDomain)
			.toList();
	}

	private Post toDomain(PostJpaEntity entity) {
		return entity.toDomain(requireCategory(entity.getCategoryId()));
	}

	// 글이 가리키는 카테고리는 지우지 않으므로 항상 있다
	private PostCategory requireCategory(Long categoryId) {
		return postCategoryJpaRepository.findById(categoryId)
			.map(PostCategoryJpaEntity::toDomain)
			.orElseThrow(() -> new IllegalStateException("글의 카테고리가 없습니다: " + categoryId));
	}

	// DB는 마이크로초까지 저장한다. 저장 직후 돌려준 값과 다시 읽은 값이 같도록 맞춰 자른다
	private Instant now() {
		return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
	}

	@Override
	public List<Long> idsWrittenBy(Long authorId) {
		return postJpaRepository.findIdsByAuthorId(authorId);
	}

	@Override
	public boolean lock(Long postId) {
		return postJpaRepository.lockForPurge(postId).isPresent();
	}

	@Override
	public void delete(Long postId) {
		postJpaRepository.deleteRow(postId);
	}
}
