package com.pawmento.community.application.port.in;

public record DeleteCommentCommand(Long memberId, Long postId, Long commentId) {
}
