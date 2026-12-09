package com.pawmento.community.adapter.out.persistence;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

import com.pawmento.community.application.exception.CommentConcurrentModificationException;
import com.pawmento.community.application.exception.PostConcurrentModificationException;
import com.pawmento.community.application.port.in.PostForReportResult;
import com.pawmento.community.application.port.out.CountPostCommentsPort;
import com.pawmento.community.application.port.out.HidePostPort;
import com.pawmento.community.application.port.out.LoadCommentPort;
import com.pawmento.community.application.port.out.LoadPostCategoryPort;
import com.pawmento.community.application.port.out.LoadPostForReportPort;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.LoadPostStatesPort;
import com.pawmento.community.application.port.out.LoadReactedPostsPort;
import com.pawmento.community.application.port.out.PostPurgePort;
import com.pawmento.community.application.port.out.SaveCommentPort;
import com.pawmento.community.application.port.out.SavePostPort;
import com.pawmento.community.application.port.out.UpdateCommentPort;
import com.pawmento.community.application.port.out.UpdatePostPort;
import com.pawmento.community.domain.Comment;
import com.pawmento.community.domain.Post;
import com.pawmento.community.domain.PostCategory;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PostPersistenceAdapter implements SavePostPort, UpdatePostPort, HidePostPort, LoadPostPort, LoadPostCategoryPort,
		LoadPostStatesPort, LoadPostForReportPort, PostPurgePort, SaveCommentPort, UpdateCommentPort, LoadCommentPort,
		CountPostCommentsPort, LoadReactedPostsPort {

	private final PostJpaRepository postJpaRepository;
	private final PostCategoryJpaRepository postCategoryJpaRepository;
	private final CommentJpaRepository commentJpaRepository;
	private final Clock clock;

	@Override
	public Long save(Post post) {
		return postJpaRepository.save(PostJpaEntity.create(post, now())).getId();
	}

	@Override
	public Long save(Comment comment) {
		return commentJpaRepository.saveAndFlush(CommentJpaEntity.create(comment, now())).getId();
	}

	@Override
	public Optional<Comment> findVisibleComment(Long postId, Long commentId) {
		return commentJpaRepository.findVisibleComment(postId, commentId).map(CommentJpaEntity::toDomain);
	}

	@Override
	public Optional<Comment> findCommentForDeletion(Long postId, Long commentId, Long memberId) {
		return commentJpaRepository.findCommentForDeletion(postId, commentId, memberId).map(CommentJpaEntity::toDomain);
	}

	@Override
	public List<Comment> findCommentPage(Long postId, Long cursor, int limit) {
		// 자동 생성 id는 양수이므로 첫 페이지는 0 이후부터 읽는다
		long afterId = cursor == null ? 0L : cursor;
		return commentJpaRepository.findCommentPage(postId, afterId, Limit.of(limit))
			.stream()
			.map(CommentJpaEntity::toDomain)
			.toList();
	}

	@Override
	public Map<Long, Long> countByPostIds(Collection<Long> postIds) {
		if (postIds.isEmpty()) {
			return Map.of();
		}
		Map<Long, Long> counts = new HashMap<>();
		for (Long postId : postIds) {
			counts.put(postId, 0L);
		}
		for (var row : commentJpaRepository.countByPostIds(postIds)) {
			counts.put(row.getPostId(), row.getCommentCount());
		}
		return counts;
	}

	@Override
	public Post update(Post post) {
		return savePostChange(PostJpaEntity.changed(post, now())).toDomain(post.getCategory());
	}

	@Override
	public void hide(Post post) {
		savePostChange(PostJpaEntity.hidden(post, now()));
	}

	private PostJpaEntity savePostChange(PostJpaEntity change) {
		try {
			PostJpaEntity saved = postJpaRepository.save(change);
			// flush해야 @Version 충돌이 커밋 때가 아니라 여기서 난다
			postJpaRepository.flush();
			return saved;
		}
		catch (OptimisticLockingFailureException e) {
			// 읽은 뒤 다른 요청이 먼저 고치거나 지우거나 숨겼다. 지운 글이 오래된 수정으로 되살아나지 않게 거절한다
			throw new PostConcurrentModificationException(e);
		}
	}

	@Override
	public Comment update(Comment comment) {
		try {
			CommentJpaEntity saved = commentJpaRepository.save(CommentJpaEntity.changed(comment, now()));
			commentJpaRepository.flush();
			return saved.toDomain();
		}
		catch (OptimisticLockingFailureException e) {
			// 지운 댓글이 오래된 수정으로 되살아나지 않게 거절한다
			throw new CommentConcurrentModificationException(e);
		}
	}

	@Override
	public Optional<Post> findById(Long postId) {
		return postJpaRepository.findByIdAndDeletedAtIsNull(postId).map(this::toDomain);
	}

	@Override
	public Optional<Post> findByIdForUpdate(Long postId) {
		return postJpaRepository.lockByIdForUpdate(postId).flatMap(this::findById);
	}

	@Override
	public Optional<Post> findVisibleByIdForInteraction(Long postId) {
		return postJpaRepository.lockForInteraction(postId).flatMap(this::findById).filter(post -> !post.isHidden());
	}

	@Override
	public Optional<List<Long>> findAttachmentIdsForReport(Long postId) {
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
				? postJpaRepository.findByCategoryIdAndDeletedAtIsNullAndHiddenAtIsNullOrderByIdDesc(categoryId,
						Limit.of(limit))
				: postJpaRepository.findByCategoryIdAndDeletedAtIsNullAndHiddenAtIsNullAndIdLessThanOrderByIdDesc(
						categoryId, cursor, Limit.of(limit));
		return found.stream().map(entity -> entity.toDomain(category)).toList();
	}

	@Override
	public List<Post> findPageByAuthor(Long authorId, boolean includeHidden, Boolean withImage, Long cursor, int limit) {
		// 첫 페이지도 같은 id 비교 조건으로 조회할 수 있게 Long.MAX_VALUE를 상한으로 쓴다
		long before = cursor == null ? Long.MAX_VALUE : cursor;
		List<PostJpaEntity> found = postJpaRepository.findPageByAuthor(authorId, includeHidden, withImage, before,
				Limit.of(limit));
		Map<Long, PostCategory> categories = loadCategories(found);
		return found.stream().map(entity -> entity.toDomain(categories.get(entity.getCategoryId()))).toList();
	}

	@Override
	public List<ReactedPost> findLikedPage(Long memberId, Long cursor, int limit) {
		long maxId = cursor == null ? Long.MAX_VALUE : cursor - 1;
		return toReactedPosts(postJpaRepository.findLikedPage(memberId, maxId, limit));
	}

	@Override
	public List<ReactedPost> findBookmarkedPage(Long memberId, Long cursor, int limit) {
		long maxId = cursor == null ? Long.MAX_VALUE : cursor - 1;
		return toReactedPosts(postJpaRepository.findBookmarkedPage(memberId, maxId, limit));
	}

	private List<ReactedPost> toReactedPosts(List<Object[]> rows) {
		// 결과 매핑 순서는 글 엔티티, 반응 행 id다.
		Map<Long, PostCategory> categories = loadCategories(rows.stream().map(row -> (PostJpaEntity) row[0]).toList());
		return rows.stream().map(row -> {
			PostJpaEntity entity = (PostJpaEntity) row[0];
			return new ReactedPost(entity.toDomain(categories.get(entity.getCategoryId())), (Long) row[1]);
		}).toList();
	}

	private Map<Long, PostCategory> loadCategories(List<PostJpaEntity> posts) {
		// 카테고리가 섞여 있어 글마다 읽지 않고, 쓰인 카테고리를 한 번에 읽어 붙인다
		return postCategoryJpaRepository
			.findAllById(posts.stream().map(PostJpaEntity::getCategoryId).collect(Collectors.toSet()))
			.stream()
			.collect(Collectors.toMap(PostCategoryJpaEntity::getId, PostCategoryJpaEntity::toDomain));
	}

	@Override
	public long countByAuthor(Long authorId, boolean includeHidden, Boolean withImage) {
		return postJpaRepository.countByAuthor(authorId, includeHidden, withImage);
	}

	@Override
	public List<PostStateRow> findStateRows(Set<Long> postIds) {
		return postJpaRepository.findStateRowsByIdIn(postIds);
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
		return postJpaRepository.lockByIdForUpdate(postId).isPresent();
	}

	@Override
	public void deleteCommentsByAuthor(Long authorId) {
		commentJpaRepository.deleteRowsByAuthorId(authorId);
	}

	@Override
	public void deleteCommentsByPost(Long postId) {
		commentJpaRepository.deleteRowsByPostId(postId);
	}

	@Override
	public void delete(Long postId) {
		postJpaRepository.deleteRow(postId);
	}
}
