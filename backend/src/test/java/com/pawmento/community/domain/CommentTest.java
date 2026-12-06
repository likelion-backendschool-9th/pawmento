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
	@DisplayName("#365-S2 앞뒤 공백을 지운 본문이 500자면 댓글을 만든다")
	void acceptsBodyWith500CharactersAfterTrimming() {
		String body = "가".repeat(500);

		Comment comment = Comment.create(POST_ID, AUTHOR_ID, " \u00A0" + body + "\u3000\n");

		assertThat(comment.getBody()).isEqualTo(body);
	}

	@Test
	@DisplayName("#365-S2 공백뿐인 본문과 501자 본문을 각각 이유와 함께 거절한다")
	void rejectsBlankAndOverlongBodies() {
		assertThatThrownBy(() -> Comment.create(POST_ID, AUTHOR_ID, "   "))
			.isInstanceOf(InvalidCommentException.class)
			.hasMessageContaining("빈 댓글");
		assertThatThrownBy(() -> Comment.create(POST_ID, AUTHOR_ID, "가".repeat(501)))
			.isInstanceOf(InvalidCommentException.class)
			.hasMessageContaining("500자 이하");
	}

}
