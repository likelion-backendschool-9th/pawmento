package com.pawmento.community.adapter.in.web;

// 필수와 길이는 여기서 검사하고 도메인(Comment)에서 한 번 더 검사한다
// 500은 Comment.BODY_MAX_LENGTH와 같은 값이다
public record CreateCommentRequest(
		@TextLength(max = 500, message = "댓글은 1~500자로 입력해 주세요.")
		String body) {
}
