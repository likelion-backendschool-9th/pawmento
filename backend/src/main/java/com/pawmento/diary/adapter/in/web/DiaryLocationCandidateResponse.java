package com.pawmento.diary.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pawmento.diary.application.port.in.DiaryLocationCandidateResult;
import java.util.Optional;

// 주소 조회가 꺼진 서버는 지금 응답 그대로 placeName을 넣지 않는다. 켜진 서버는 주소가 없으면 placeName:null이다 (#678-R9)
record DiaryLocationCandidateResponse(
    Long sourceAssetId,
    Double latitude,
    Double longitude,
    @JsonInclude(JsonInclude.Include.NON_NULL) Optional<String> placeName) {
  static DiaryLocationCandidateResponse from(DiaryLocationCandidateResult r) {
    return new DiaryLocationCandidateResponse(
        r.sourceAssetId(),
        r.latitude(),
        r.longitude(),
        r.addressLookup() ? Optional.ofNullable(r.placeName()) : null);
  }

  @Override
  public String toString() {
    return "DiaryLocationCandidateResponse[REDACTED]";
  }
}
