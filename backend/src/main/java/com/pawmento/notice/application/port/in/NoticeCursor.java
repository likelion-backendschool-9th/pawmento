package com.pawmento.notice.application.port.in;

import java.time.Instant;

// 회원 목록의 이어보기 기준: 앞 묶음 마지막 공지의 (작성 시각, ID) (#1065-R4).
// 공지가 지워져도 값으로 비교하므로 이어진다. 문자열 모양은 웹 어댑터가 정한다
public record NoticeCursor(Instant createdAt, long noticeId) {
}
