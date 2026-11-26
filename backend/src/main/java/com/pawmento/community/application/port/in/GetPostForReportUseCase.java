package com.pawmento.community.application.port.in;

import java.util.Optional;

// 신고(report)가 접수할 때 대상 글을 한 번 읽는 입력 포트. 없는 글과 지운 글은 빈 결과다.
// 404 문구는 신고 쪽이 정하므로 여기서는 예외를 던지지 않는다
public interface GetPostForReportUseCase {

	Optional<PostForReportResult> get(GetPostForReportQuery query);

}
