package com.pawmento.report.application.port.in;

// 처리·기각한 지 1년이 지난 신고의 보관본(제목·본문·이미지 참조)과 상세 사유를 지우고, 이번에 바꾼 신고 수를 돌려준다 (#649).
// 매일 도는 정리 스케줄러가 부른다
public interface PurgeExpiredReportSnapshotsUseCase {

	int purgeExpired();

}
