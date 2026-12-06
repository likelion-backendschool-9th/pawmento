package com.pawmento.community.application.port.in;

public record EditCommentCommand(Long memberId, Long postId, Long commentId, String body) {
}
