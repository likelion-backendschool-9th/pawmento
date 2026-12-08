package com.pawmento.community.application.port.in;

public interface HidePostForReportUseCase {

	// 신고(report) 도메인이 자신의 트랜잭션 안에서 호출한다.
	void hide(Long postId, Long expectedVersion);

}
