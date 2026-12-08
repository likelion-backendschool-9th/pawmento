package com.pawmento.report.application.service;

import org.springframework.stereotype.Service;

import com.pawmento.report.application.exception.ReportImageNotFoundException;
import com.pawmento.report.application.port.in.GetReportImageUseCase;
import com.pawmento.report.application.port.out.CheckReportAdminAccessPort;
import com.pawmento.report.application.port.out.LoadReportSnapshotAttachmentPort;
import com.pawmento.report.application.port.out.ReadReportImagePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetReportImageService implements GetReportImageUseCase {

	private final CheckReportAdminAccessPort access;
	private final LoadReportSnapshotAttachmentPort attachments;
	private final ReadReportImagePort images;

	// 403(관리자 아님)과 404(관계 없음)를 여기서 가른다. media가 파일을 열기 직전에 같은 확인을 한 번 더 한다.
	// 트랜잭션을 열지 않는다. 열면 media의 확인이 이 트랜잭션에 참여해 여기서 읽은 회원을 다시 쓸 수 있다 (PR #1021 리뷰)
	@Override
	public File get(Long memberId, Long reportId, Long assetId, boolean thumbnail) {
		access.requireAdmin(memberId);
		if (!attachments.existsInSnapshot(reportId, assetId)) {
			throw new ReportImageNotFoundException();
		}
		return images.read(memberId, reportId, assetId, thumbnail);
	}

}
