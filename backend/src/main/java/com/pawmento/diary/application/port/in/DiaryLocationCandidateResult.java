package com.pawmento.diary.application.port.in;

// addressLookup: 후보 주소 조회를 켠 서버인지. 꺼져 있으면 응답에 placeName을 넣지 않는다 (#678-R9)
public record DiaryLocationCandidateResult(
    Long sourceAssetId,
    Double latitude,
    Double longitude,
    boolean addressLookup,
    String placeName) {
  @Override
  public String toString() {
    return "DiaryLocationCandidateResult[REDACTED]";
  }
}
