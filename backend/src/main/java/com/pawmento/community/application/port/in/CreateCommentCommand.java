package com.pawmento.community.application.port.in;

public record CreateCommentCommand(Long memberId, Long postId, String body) {
}
