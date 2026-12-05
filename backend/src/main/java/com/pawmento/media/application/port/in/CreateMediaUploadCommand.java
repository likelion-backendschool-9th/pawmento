package com.pawmento.media.application.port.in;

// locationConsent가 null이면 화면이 사진별 동의를 보내지 않은 것이다. 다이어리 사진이면 서버가 회원의 위치 동의로 정한다 (#678-R1)
public record CreateMediaUploadCommand(
    Long memberId,
    Long petId,
    String purpose,
    String filename,
    String mimeType,
    long sizeBytes,
    Boolean locationConsent,
    String locationPolicyVersion) {
  public CreateMediaUploadCommand(
      Long memberId,
      Long petId,
      String purpose,
      String filename,
      String mimeType,
      long sizeBytes,
      boolean locationConsent) {
    this(memberId, petId, purpose, filename, mimeType, sizeBytes, locationConsent, null);
  }
}
