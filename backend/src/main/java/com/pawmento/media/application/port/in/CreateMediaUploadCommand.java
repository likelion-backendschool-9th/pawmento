package com.pawmento.media.application.port.in;

public record CreateMediaUploadCommand(
    Long memberId,
    Long petId,
    String purpose,
    String filename,
    String mimeType,
    long sizeBytes,
    boolean locationConsent,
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
