package com.pawmento.report.application.port.out;

import com.pawmento.report.application.port.in.GetReportImageUseCase.File;

// media가 요청한 회원의 권한과 신고·이미지 관계를 한 번 더 확인한 뒤 파일을 연다 (#865)
public interface ReadReportImagePort {

	File read(Long memberId, Long reportId, Long assetId, boolean thumbnail);

}
