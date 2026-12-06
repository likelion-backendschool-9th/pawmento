package com.pawmento.community.application.port.in;

import java.util.List;

// 더 불러올 댓글이 없으면 nextCursor는 null이다
public record CommentPageResult(List<CommentResult> comments, Long nextCursor) {
}
