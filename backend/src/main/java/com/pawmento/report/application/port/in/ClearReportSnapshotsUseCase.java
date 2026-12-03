package com.pawmento.report.application.port.in;

// 회원 하드 삭제(#155-R6, #511)가 부른다. 하드 삭제 트랜잭션 안에서만 부를 수 있다
public interface ClearReportSnapshotsUseCase {

	// 그 회원 글에 대한 신고의 보관본(제목·본문·이미지 참조)을 비우고 snapshot_cleared_at을 적는다. 처리 대기 신고에도 적용한다.
	// 신고 행과 상태·대상 작성자는 남기고, 그 회원이 한 신고는 건드리지 않는다 (#155-S35, Q6·Q7)
	void clearOfAuthor(Long memberId);

}
