package com.pawmento.diary.application.port.in;

public record DiaryLocationCandidateResult(Long sourceAssetId, Double latitude, Double longitude) {
  @Override
  public String toString() {
    return "DiaryLocationCandidateResult[REDACTED]";
  }
}
