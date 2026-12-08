package com.pawmento.media.application.port.in;

// 신고 증거 이미지를 읽는 요청. 서비스가 memberId의 관리자 권한과 신고·이미지 관계를 report에 다시 묻는다 (#865)
public record GetReportEvidenceMediaQuery(
    Long memberId, Long reportId, Long assetId, boolean thumbnail) {}
