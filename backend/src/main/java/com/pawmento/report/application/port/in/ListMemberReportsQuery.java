package com.pawmento.report.application.port.in;

// 관리자가 회원 한 명의 관련 신고를 읽는다 (#748-R2). beforeReportId는 앞 페이지의 마지막 신고 ID이고 없으면 첫 페이지다
public record ListMemberReportsQuery(Long adminId, Long memberId, int size, Long beforeReportId) {
}
