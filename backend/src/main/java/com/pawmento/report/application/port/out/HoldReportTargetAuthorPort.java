package com.pawmento.report.application.port.out;

// 신고를 저장할 때까지 대상 작성자가 하드 삭제되지 않게 잡는다. 작성자의 회원 행만 잡고 대상 행은 잠그지 않는다 (#583)
public interface HoldReportTargetAuthorPort {

	void hold(Long authorId);

}
