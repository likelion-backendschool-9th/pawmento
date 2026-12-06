package com.pawmento.community.application.port.in;

// size의 기본값과 범위, cursor의 범위는 웹 요청(ListPostsRequest)이 검사한다. cursor는 첫 페이지면 null이다 (#361-S3)
// media가 null이면 이미지 유무와 상관없이 모두다 (#361-S15)
public record ListAuthorPostsQuery(Long memberId, Long authorId, PostMediaFilter media, int size, Long cursor) {
}
