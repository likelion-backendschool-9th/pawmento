package com.pawmento.report.application.port.in;

// media가 신고 증거 이미지를 열기 전에 묻는다 (#865). 예외 없이 참·거짓만 돌려준다.
// 회원이 지금 DB 역할로 관리자이고, 신고가 있고 보관본이 정리되지 않았으며, 그 보관본이 assetId를 가리킬 때만 참이다
public interface CanReadReportEvidenceUseCase {

	boolean canRead(Long memberId, Long reportId, Long assetId);

}
