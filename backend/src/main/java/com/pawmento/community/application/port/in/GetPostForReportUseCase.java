package com.pawmento.community.application.port.in;

import java.util.List;
import java.util.Optional;

// 신고 접수에 필요한 글과 첨부를 읽는다. 없거나 지웠거나 숨긴 글은 빈 결과다.
// 404 문구는 신고 쪽이 정하므로 여기서는 예외를 던지지 않는다
public interface GetPostForReportUseCase {

	Optional<List<Long>> getAttachmentIds(GetPostForReportQuery query);

	Optional<PostForReportResult> get(GetPostForReportQuery query);

}
