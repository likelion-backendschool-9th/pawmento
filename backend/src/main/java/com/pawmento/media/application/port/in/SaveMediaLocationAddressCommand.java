package com.pawmento.media.application.port.in;

// 후보 조회에서 찾은 대표 좌표의 주소. consentRevision은 주소를 찾을 때 읽은 후보의 동의 차수다 (#678-R3)
public record SaveMediaLocationAddressCommand(Long assetId, long consentRevision, String placeName) {
  @Override
  public String toString() {
    return "SaveMediaLocationAddressCommand[REDACTED]";
  }
}
