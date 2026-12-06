package com.pawmento.community.application.port.in;

// size의 기본값과 범위, cursor의 범위는 웹 요청이 검사한다. 첫 페이지의 cursor는 null이다
public record ListCommentsQuery(Long memberId, Long postId, int size, Long cursor) {
}
