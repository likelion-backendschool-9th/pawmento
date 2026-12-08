package com.pawmento.media.application.port.out;

// 요청한 회원이 지금 관리자이고, 보관본이 정리되지 않은 그 신고가 이 자산을 가리키는지 report에 묻는다 (#865)
public interface CheckReportEvidenceAccessPort {
  boolean canRead(Long memberId, Long reportId, Long assetId);
}
