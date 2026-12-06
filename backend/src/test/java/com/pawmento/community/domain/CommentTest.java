package com.pawmento.community.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.community.domain.exception.InvalidCommentException;

class CommentTest {

	private static final Long POST_ID = 1L;
	private static final Long AUTHOR_ID = 2L;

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
	@DisplayName("#365-S7 공백뿐인 본문으로 고치려 하면 거절한다")
	void rejectsBlankBodyOnEdit() {
		Comment comment = Comment.create(POST_ID, AUTHOR_ID, "처음 글");

		assertThatThrownBy(() -> comment.edit(AUTHOR_ID, "   "))
			.isInstanceOf(InvalidCommentException.class);
		assertThat(comment.getBody()).isEqualTo("처음 글");
	}

}
