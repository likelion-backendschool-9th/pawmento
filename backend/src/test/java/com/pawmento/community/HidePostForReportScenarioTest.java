package com.pawmento.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.community.application.exception.PostConcurrentModificationException;
import com.pawmento.community.application.port.in.HidePostForReportUseCase;
import com.pawmento.community.application.port.in.ListPostStatesUseCase;
import com.pawmento.community.application.port.in.PostStateResult;
import com.pawmento.community.application.port.in.PostStateResult.State;
import com.pawmento.support.PawmentoSpringTest;

@PawmentoSpringTest
class HidePostForReportScenarioTest {

	@Autowired
	private HidePostForReportUseCase hidePostForReportUseCase;

	@Autowired
	private ListPostStatesUseCase listPostStatesUseCase;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transaction;

	@Test
	@DisplayName("#864-S2 신고 처리에서 글을 숨기면 숨김 시각과 새 버전이 저장되고 작성 내용은 그대로다")
	void hidesVisiblePostWithMatchingVersion() {
		long postId = insertPost(3L);
		Map<String, Object> before = readPost(postId);

		transaction.executeWithoutResult(status -> hidePostForReportUseCase.hide(postId, 3L));

		transaction.executeWithoutResult(status -> {
			Map<String, Object> hidden = readPost(postId);
			assertThat(hidden.get("hidden_at")).isNotNull();
			assertThat(hidden.get("deleted_at")).isNull();
			assertThat(hidden).containsEntry("version", 4L)
				.containsEntry("title", "원래 제목")
				.containsEntry("body", "원래 본문")
				.containsEntry("updated_at", before.get("updated_at"));
			assertThat(listPostStatesUseCase.list(Set.of(postId)))
				.containsExactly(new PostStateResult(postId, State.HIDDEN, 4L));
		});
	}

	@Test
	@DisplayName("#864-S3 [경계] 숨긴 글·지운 글·없는 글을 숨기려 해도 예외나 상태 변경이 없다")
	void leavesHiddenDeletedAndMissingPostsAlone() {
		long hiddenPostId = insertPost(4L);
		long deletedPostId = insertPost(2L);
		long missingPostId = Long.MAX_VALUE;
		jdbcTemplate.update("UPDATE posts SET hidden_at = now() WHERE id = ?", hiddenPostId);
		jdbcTemplate.update("UPDATE posts SET deleted_at = now() WHERE id = ?", deletedPostId);
		Map<String, Object> hidden = readPost(hiddenPostId);
		Map<String, Object> deleted = readPost(deletedPostId);

		transaction.executeWithoutResult(status -> {
			hidePostForReportUseCase.hide(hiddenPostId, 0L);
			hidePostForReportUseCase.hide(deletedPostId, 0L);
			hidePostForReportUseCase.hide(missingPostId, null);
		});

		transaction.executeWithoutResult(status -> {
			assertThat(readPost(hiddenPostId)).as("숨긴 글 %s", hiddenPostId).isEqualTo(hidden);
			assertThat(readPost(deletedPostId)).as("지운 글 %s", deletedPostId).isEqualTo(deleted);
			assertThat(listPostStatesUseCase.list(Set.of(missingPostId))).isEmpty();
		});
	}

	@Test
	@DisplayName("#864-S4 공개 글의 기대 버전이 다르거나 없으면 충돌로 거절하고 글은 그대로다")
	void rejectsStaleOrMissingVersionForVisiblePost() {
		long postId = insertPost(4L);

		assertThatThrownBy(() -> transaction.executeWithoutResult(status -> hidePostForReportUseCase.hide(postId, 3L)))
			.isInstanceOf(PostConcurrentModificationException.class);
		assertThatThrownBy(() -> transaction.executeWithoutResult(status -> hidePostForReportUseCase.hide(postId, null)))
			.isInstanceOf(PostConcurrentModificationException.class);

		transaction.executeWithoutResult(status -> {
			Map<String, Object> row = readPost(postId);
			assertThat(row.get("hidden_at")).isNull();
			assertThat(row.get("deleted_at")).isNull();
			assertThat(row.get("version")).isEqualTo(4L);
		});
	}

	private long insertPost(long version) {
		// 작성자 id -1은 실제 회원과 겹치지 않는다. 1이면 나중에 가입한 회원의 글로 남는다
		return jdbcTemplate.queryForObject("""
				INSERT INTO posts (author_id, category_id, title, body, created_at, updated_at, version)
				SELECT -1, c.id, '원래 제목', '원래 본문', now(), now(), ?
				FROM post_categories c WHERE c.code = 'CARE'
				RETURNING id
				""", Long.class, version);
	}

	private Map<String, Object> readPost(long id) {
		return jdbcTemplate.queryForMap("""
				SELECT title, body, updated_at, hidden_at, deleted_at, version FROM posts WHERE id = ?
				""", id);
	}

}
