package com.pawmento.media.application.port.in;

// 관리자가 신고 당시 글 이미지를 읽는다. 작성자가 이미지를 빼거나 글을 지워 파일만 보존한 자산도 읽는다 (#865).
// 요청한 회원이 지금 관리자이고 그 신고의 보관본이 이 자산을 가리킬 때만 읽고, 아니면 없음(404)과 같이 거절한다
public interface GetReportEvidenceMediaUseCase {
  GetMediaPreviewResult get(GetReportEvidenceMediaQuery query);
}
