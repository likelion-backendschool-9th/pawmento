package com.pawmento.community.adapter.in.web;

// 댓글 본문은 도메인에서 검증한다
public record CreateCommentRequest(String body) {
}
