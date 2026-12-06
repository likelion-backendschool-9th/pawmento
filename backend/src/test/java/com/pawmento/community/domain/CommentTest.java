package com.pawmento.community.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.community.domain.exception.InvalidCommentException;
import com.pawmento.community.domain.exception.NotCommentAuthorException;

class CommentTest {

	private static final Long POST_ID = 1L;
	private static final Long AUTHOR_ID = 2L;
	private static final Long OTHER_MEMBER_ID = 3L;

	@Test
	@DisplayName("#365-S2 [경계] 앞뒤 공백을 지운 본문이 500자면 만들고 501자면 거절한다")
	void validatesBodyLengthAfterTrimming() {
		String body = "가".repeat(500);

		Comment comment = Comment.create(POST_ID, AUTHOR_ID, " \u00A0" + body + "\u3000\n");

		assertThat(comment.getBody()).isEqualTo(body);
		assertThatThrownBy(() -> Comment.create(POST_ID, AUTHOR_ID, body + "가"))
			.isInstanceOf(InvalidCommentException.class)
			.hasMessageContaining("500자 이하");
	}

	@Test
	@DisplayName("#365-S2 공백뿐인 본문은 빈 댓글로 거절한다")
	void rejectsBlankBody() {
		assertThatThrownBy(() -> Comment.create(POST_ID, AUTHOR_ID, "   "))
			.isInstanceOf(InvalidCommentException.class)
			.hasMessageContaining("빈 댓글");
	}

	@Test
	@DisplayName("#365-S7 작성자가 본문을 고치면 앞뒤 공백을 지우고 작성 시각은 유지한다")
	void authorEditsBody() {
		Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
		Comment comment = Comment.restore(1L, POST_ID, AUTHOR_ID, "처음 글", createdAt, null, null, 0L);

		comment.edit(AUTHOR_ID, " 고친 글 ");

		assertThat(comment.getBody()).isEqualTo("고친 글");
		assertThat(comment.getCreatedAt()).isEqualTo(createdAt);
		assertThat(comment.getEditedAt()).isNull();
	}

	@Test
	@DisplayName("#365-S8 다른 회원은 댓글을 고칠 수 없다")
	void rejectsEditByOtherMember() {
		Comment comment = Comment.create(POST_ID, AUTHOR_ID, "처음 글");

		assertThatThrownBy(() -> comment.edit(OTHER_MEMBER_ID, "고친 글"))
			.isInstanceOf(NotCommentAuthorException.class);
		assertThat(comment.getBody()).isEqualTo("처음 글");
	}

	@Test
	@DisplayName("#365-S7 공백뿐인 본문으로 고치려 하면 거절한다")
	void rejectsBlankBodyOnEdit() {
		Comment comment = Comment.create(POST_ID, AUTHOR_ID, "처음 글");

		assertThatThrownBy(() -> comment.edit(AUTHOR_ID, "   "))
			.isInstanceOf(InvalidCommentException.class);
		assertThat(comment.getBody()).isEqualTo("처음 글");
	}

	@Test
	@DisplayName("#365-S9 작성자가 댓글을 지우면 삭제 상태가 되고 본문은 남는다")
	void authorDeletesComment() {
		Comment comment = Comment.create(POST_ID, AUTHOR_ID, "처음 글");

		comment.delete(AUTHOR_ID);

		assertThat(comment.isDeleted()).isTrue();
		assertThat(comment.getBody()).isEqualTo("처음 글");
		assertThat(comment.getDeletedAt()).isNull();
	}

	@Test
	@DisplayName("#365-S8 다른 회원은 댓글을 지울 수 없다")
	void rejectsDeleteByOtherMember() {
		Comment comment = Comment.create(POST_ID, AUTHOR_ID, "처음 글");

		assertThatThrownBy(() -> comment.delete(OTHER_MEMBER_ID))
			.isInstanceOf(NotCommentAuthorException.class);
		assertThat(comment.isDeleted()).isFalse();
	}

}
