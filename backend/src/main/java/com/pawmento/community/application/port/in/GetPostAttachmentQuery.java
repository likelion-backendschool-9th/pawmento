package com.pawmento.community.application.port.in;

public record GetPostAttachmentQuery(Long memberId, Long postId, Long assetId, boolean thumbnail) {
}
