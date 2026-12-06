package com.pawmento.community.domain;

import java.time.Instant;

import com.pawmento.community.domain.exception.InvalidCommentException;
import com.pawmento.community.domain.exception.NotCommentAuthorException;

import lombok.Getter;

@Getter
public class Comment {

	public static final int BODY_MAX_LENGTH = 500;

	private Long id;
	private final Long postId;
	private final Long authorId;
	private String body;
	private Instant createdAt;
	private Instant editedAt;
	private Instant deletedAt;
	// 지우면 true가 되고, 영속성 어댑터가 deleted_at을 채운다
	private boolean deleted;
	private Long version;

	private Comment(Long postId, Long authorId, String body) {
		this.postId = postId;
		this.authorId = authorId;
		this.body = body;
	}

	public static Comment create(Long postId, Long authorId, String body) {
		if (postId == null) {
			throw new InvalidCommentException("댓글을 달 글이 필요합니다.");
		}
		if (authorId == null) {
			throw new InvalidCommentException("작성자가 필요합니다.");
		}
		return new Comment(postId, authorId, requireBody(body));
	}

	// 이미 저장된 값에는 생성 규칙을 다시 적용하지 않는다
	public static Comment restore(Long id, Long postId, Long authorId, String body, Instant createdAt, Instant editedAt,
			Instant deletedAt, Long version) {
		Comment comment = new Comment(postId, authorId, body);
		comment.id = id;
		comment.createdAt = createdAt;
		comment.editedAt = editedAt;
		comment.deletedAt = deletedAt;
		comment.deleted = deletedAt != null;
		comment.version = version;
		return comment;
	}

	// 본문이 같아도 수정 요청은 저장하고, 고친 시각은 영속성 어댑터가 채운다
	public void edit(Long memberId, String body) {
		requireWrittenBy(memberId);
		this.body = requireBody(body);
	}

	public void delete(Long memberId) {
		requireWrittenBy(memberId);
		this.deleted = true;
	}

	public void requireWrittenBy(Long memberId) {
		if (!authorId.equals(memberId)) {
			throw new NotCommentAuthorException();
		}
	}

	private static String requireBody(String body) {
		String stripped = body == null ? "" : strip(body);
		if (stripped.isEmpty()) {
			throw new InvalidCommentException("빈 댓글은 쓸 수 없습니다.");
		}
		if (stripped.length() > BODY_MAX_LENGTH) {
			throw new InvalidCommentException("댓글은 " + BODY_MAX_LENGTH + "자 이하로 써 주세요.");
		}
		return stripped;
	}

	// 글과 같은 기준으로 앞뒤 공백을 지운다. 프론트엔드의 trim()과 같다
	private static String strip(String value) {
		int start = 0;
		int end = value.length();
		while (start < end && isSpace(value.charAt(start))) {
			start++;
		}
		while (end > start && isSpace(value.charAt(end - 1))) {
			end--;
		}
		return value.substring(start, end);
	}

	private static boolean isSpace(char c) {
		return (c >= '\t' && c <= '\r') || c == '\uFEFF' || Character.isSpaceChar(c);
	}

}
