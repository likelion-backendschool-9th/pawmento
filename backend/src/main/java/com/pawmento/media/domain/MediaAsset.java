package com.pawmento.media.domain;

import com.pawmento.media.domain.exception.*;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Getter;

@Getter
public class MediaAsset {
  public static final long MAX_FILE_BYTES = 15L * 1024 * 1024;
  private static final Set<String> IMAGES = Set.of("image/jpeg", "image/png", "image/webp");
  private static final Set<String> AUDIO =
      Set.of("audio/webm", "audio/ogg", "audio/mp4", "audio/mpeg");
  private Long id;
  private Long uploaderMemberId;
  private Long petId;
  private boolean registrationUpload;
  private MediaPurpose purpose;
  private MediaType mediaType;
  private String originalFilename;
  private String declaredMimeType;
  private long declaredSizeBytes;
  private String temporaryStorageKey;
  private MediaUploadStatus status;
  private Instant createdAt;
  private Instant expiresAt;
  private Instant updatedAt;
  private Long receivedSizeBytes;
  private String sha256;
  private String failureReason;
  private boolean temporaryFileDeleted;
  private Long version;
  private VerifiedMedia verified;
  private Instant readyAt;
  private Instant unattachedExpiresAt;
  private Instant deletedAt;
  // 상태는 삭제됐지만 파일은 신고 증거로 남겨 둔 시각이다.
  private Instant filesRetainedAt;
  private int referenceCount;
  private MediaLocationConsent locationConsent = MediaLocationConsent.none();

  private MediaAsset() {}

  public static MediaAsset create(
      Long memberId,
      Long petId,
      String purpose,
      String filename,
      String mime,
      long size,
      String key,
      Instant now) {
    return create(memberId, petId, purpose, filename, mime, size, key, now, MediaPolicy.defaults());
  }

  public static MediaAsset create(
      Long memberId,
      Long petId,
      String purpose,
      String filename,
      String mime,
      long size,
      String key,
      Instant now,
      MediaPolicy policy) {
    if (memberId == null || memberId <= 0)
      throw new InvalidMediaException(InvalidMediaException.Reason.IDENTITY_REQUIRED);
    if (filename == null
        || filename.isBlank()
        || filename.length() > 255
        || filename.indexOf('/') >= 0
        || filename.indexOf('\\') >= 0
        || filename.chars().anyMatch(Character::isISOControl))
      throw new InvalidMediaException(InvalidMediaException.Reason.INVALID_FILENAME);
    if (size <= 0) throw new InvalidMediaException(InvalidMediaException.Reason.EMPTY_FILE);
    if (size > MAX_FILE_BYTES) throw new MediaSizeLimitExceededException();
    String normalized = mime == null ? "" : mime.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
    MediaType type;
    if (IMAGES.contains(normalized)) type = MediaType.IMAGE;
    else if (AUDIO.contains(normalized)) type = MediaType.AUDIO;
    else throw new UnsupportedMediaFormatException();
    MediaPurpose target;
    try {
      target = MediaPurpose.valueOf(purpose);
    } catch (RuntimeException e) {
      throw new InvalidMediaException(InvalidMediaException.Reason.INVALID_PURPOSE);
    }
    if (!target.acceptsPetId(petId))
      throw new InvalidMediaException(
          target == MediaPurpose.COMMUNITY_POST_ATTACHMENT || target == MediaPurpose.MEMBER_PROFILE
              ? InvalidMediaException.Reason.PET_NOT_ALLOWED
              : InvalidMediaException.Reason.IDENTITY_REQUIRED);
    // 프로필 사진과 커뮤니티 글 이미지는 사진만 받는다 (#361-S9, #1096)
    if ((target == MediaPurpose.PET_PROFILE || target == MediaPurpose.COMMUNITY_POST_ATTACHMENT
            || target == MediaPurpose.MEMBER_PROFILE)
        && type != MediaType.IMAGE) throw new UnsupportedMediaFormatException();
    if (key == null || !key.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
      throw new InvalidMediaException(InvalidMediaException.Reason.INVALID_STORAGE_KEY);
    MediaAsset a = new MediaAsset();
    a.uploaderMemberId = memberId;
    a.petId = petId;
    a.purpose = target;
    a.registrationUpload = target == MediaPurpose.PET_PROFILE && petId == null;
    a.mediaType = type;
    a.originalFilename = filename.strip();
    a.declaredMimeType = normalized;
    a.declaredSizeBytes = size;
    a.temporaryStorageKey = key;
    a.status = MediaUploadStatus.PENDING;
    a.createdAt = now;
    a.updatedAt = now;
    a.expiresAt = now.plus(policy.sessionTtl());
    return a;
  }

  public static MediaAsset restore(
      Long id,
      Long memberId,
      Long petId,
      MediaPurpose purpose,
      MediaType type,
      String filename,
      String mime,
      long size,
      String key,
      MediaUploadStatus status,
      Instant created,
      Instant expires,
      Instant updated,
      Long received,
      String checksum,
      String failure,
      boolean cleaned,
      Long version,
      VerifiedMedia verified,
      Instant readyAt,
      Instant unattachedExpiresAt,
      Instant deletedAt,
      Instant filesRetainedAt,
      int referenceCount,
      boolean registrationUpload,
      MediaLocationConsent locationConsent) {
    MediaAsset a = new MediaAsset();
    a.id = id;
    a.uploaderMemberId = memberId;
    a.petId = petId;
    a.purpose = purpose;
    a.mediaType = type;
    a.originalFilename = filename;
    a.declaredMimeType = mime;
    a.declaredSizeBytes = size;
    a.temporaryStorageKey = key;
    a.status = status;
    a.createdAt = created;
    a.expiresAt = expires;
    a.updatedAt = updated;
    a.receivedSizeBytes = received;
    a.sha256 = checksum;
    a.failureReason = failure;
    a.temporaryFileDeleted = cleaned;
    a.version = version;
    a.verified = verified;
    a.readyAt = readyAt;
    a.unattachedExpiresAt = unattachedExpiresAt;
    a.deletedAt = deletedAt;
    a.filesRetainedAt = filesRetainedAt;
    a.referenceCount = referenceCount;
    a.registrationUpload = registrationUpload;
    a.locationConsent = locationConsent;
    a.requireValidSnapshot();
    return a;
  }

  private void requireValidSnapshot() {
    if (id == null
        || id <= 0
        || uploaderMemberId == null
        || uploaderMemberId <= 0
        || purpose == null
        || !purpose.acceptsPetId(petId)
        || (registrationUpload && purpose != MediaPurpose.PET_PROFILE)
        || (purpose == MediaPurpose.PET_PROFILE && petId == null
            && (!registrationUpload || referenceCount != 0))
        || ((purpose == MediaPurpose.COMMUNITY_POST_ATTACHMENT
                || purpose == MediaPurpose.PET_PROFILE
                || purpose == MediaPurpose.MEMBER_PROFILE)
            && mediaType != MediaType.IMAGE)
        || mediaType == null
        || originalFilename == null
        || originalFilename.isBlank()
        || declaredMimeType == null
        || declaredSizeBytes <= 0
        || declaredSizeBytes > MAX_FILE_BYTES
        || temporaryStorageKey == null
        || !temporaryStorageKey.matches(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        || status == null
        || createdAt == null
        || expiresAt == null
        || updatedAt == null
        || !expiresAt.isAfter(createdAt)
        || updatedAt.isBefore(createdAt)
        || locationConsent == null
        || (locationConsent.revision() > 0
            && (purpose != MediaPurpose.DIARY_ATTACHMENT || mediaType != MediaType.IMAGE))
        || (locationConsent.grantedAt() != null && locationConsent.grantedAt().isBefore(createdAt))
        || (locationConsent.grantedAt() != null && locationConsent.grantedAt().isAfter(updatedAt))
        || (locationConsent.revokedAt() != null && locationConsent.revokedAt().isAfter(updatedAt))
        || referenceCount < 0
        || (referenceCount > 0 && status != MediaUploadStatus.READY)
        || version == null
        || version < 0) throw new InvalidMediaStateException();
    if ((mediaType == MediaType.IMAGE && !IMAGES.contains(declaredMimeType))
        || (mediaType == MediaType.AUDIO && !AUDIO.contains(declaredMimeType)))
      throw new InvalidMediaStateException();
    if ((receivedSizeBytes == null) != (sha256 == null)
        || (receivedSizeBytes != null
            && (receivedSizeBytes != declaredSizeBytes || !sha256.matches("[0-9a-f]{64}"))))
      throw new InvalidMediaStateException();
    if ((status == MediaUploadStatus.PROCESSING || status == MediaUploadStatus.READY)
        && receivedSizeBytes == null) throw new InvalidMediaStateException();
    if (status == MediaUploadStatus.READY
        && (verified == null || readyAt == null || unattachedExpiresAt == null))
      throw new InvalidMediaStateException();
    if (verified != null
        && (readyAt == null
            || unattachedExpiresAt == null
            || readyAt.isBefore(createdAt)
            || updatedAt.isBefore(readyAt)
            || !unattachedExpiresAt.isAfter(readyAt)
            || (mediaType == MediaType.IMAGE) != verified.mimeType().startsWith("image/")))
      throw new InvalidMediaStateException();
    if (verified == null && (readyAt != null || unattachedExpiresAt != null))
      throw new InvalidMediaStateException();
    if ((status == MediaUploadStatus.PENDING
            || status == MediaUploadStatus.UPLOADING
            || status == MediaUploadStatus.PROCESSING
            || status == MediaUploadStatus.REJECTED)
        && verified != null) throw new InvalidMediaStateException();
    if ((status == MediaUploadStatus.DELETED) != (deletedAt != null)
        || (filesRetainedAt != null && status != MediaUploadStatus.DELETED)
        || (status == MediaUploadStatus.DELETED && (!temporaryFileDeleted || referenceCount != 0)))
      throw new InvalidMediaStateException();
  }

  public void requireOwner(Long memberId, Long requestedPetId) {
    // 반려동물 자산을 petId 없이 요청하면 다른 반려동물이 아니라 필요한 값을 빠뜨린 요청이다 (#79-S1, #361-S9)
    if (petId != null && requestedPetId == null)
      throw new InvalidMediaException(InvalidMediaException.Reason.IDENTITY_REQUIRED);
    if (!Objects.equals(petId, requestedPetId))
      throw new MediaAccessDeniedException(MediaAccessDeniedException.Reason.WRONG_PET);
    if (!uploaderMemberId.equals(memberId))
      throw new MediaAccessDeniedException(MediaAccessDeniedException.Reason.NOT_UPLOADER);
  }

  public void requireDiaryOwner(Long memberId, Long requestedPetId) {
    requireOwner(memberId, requestedPetId);
    if (purpose != MediaPurpose.DIARY_ATTACHMENT)
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.ATTACHMENT_UNAVAILABLE);
  }

  public void requireAttached(Long requestedPetId) {
    requireAttached(requestedPetId, MediaPurpose.DIARY_ATTACHMENT);
  }

  public void requireAttached(Long requestedPetId, MediaPurpose requestedPurpose) {
    requireReadyFor(requestedPetId, requestedPurpose);
    if (referenceCount <= 0)
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.ATTACHMENT_UNAVAILABLE);
  }

  public void requireLinkedPetProfile(Long requestedPetId) {
    requireReadyFor(requestedPetId, MediaPurpose.PET_PROFILE);
  }

  private void requireReadyFor(Long requestedPetId, MediaPurpose requestedPurpose) {
    if (!Objects.equals(petId, requestedPetId)
        || purpose != requestedPurpose
        || status != MediaUploadStatus.READY)
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.ATTACHMENT_UNAVAILABLE);
  }

  public void requireAvailableForPetRegistration(Instant now) {
    if (!registrationUpload
        || petId != null
        || status != MediaUploadStatus.READY
        || referenceCount != 0
        || !now.isBefore(unattachedExpiresAt))
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.ATTACHMENT_UNAVAILABLE);
  }

  public void attachToNewPet(Long newPetId, Instant now) {
    requireAvailableForPetRegistration(now);
    if (newPetId == null || newPetId <= 0)
      throw new InvalidMediaException(InvalidMediaException.Reason.IDENTITY_REQUIRED);
    petId = newPetId;
    acquireReference(now);
  }

  public void acquireReference(Instant now) {
    if (status != MediaUploadStatus.READY
        || (referenceCount == 0 && !now.isBefore(unattachedExpiresAt)))
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.ATTACHMENT_UNAVAILABLE);
    referenceCount = Math.addExact(referenceCount, 1);
    updatedAt = now;
  }

  public void releaseReference(Instant now) {
    if (status != MediaUploadStatus.READY || referenceCount <= 0)
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.ATTACHMENT_UNAVAILABLE);
    referenceCount--;
    updatedAt = now;
  }

  public void grantLocationConsent(String version, Instant now) {
    if (purpose != MediaPurpose.DIARY_ATTACHMENT
        || mediaType != MediaType.IMAGE
        || status != MediaUploadStatus.PENDING
        || locationConsent.revision() != 0)
      throw new InvalidMediaException(InvalidMediaException.Reason.INVALID_LOCATION_TARGET);
    locationConsent = MediaLocationConsent.grant(version, now);
    updatedAt = now;
  }

  public boolean revokeLocationConsent(Instant now) {
    if (!locationConsent.granted()) return false;
    locationConsent = locationConsent.revoke(now);
    updatedAt = now;
    if (status == MediaUploadStatus.PENDING) requestDeletion(now);
    return true;
  }

  private void requireUploadConsentNotRevoked() {
    if (locationConsent.revokedAt() != null)
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.LOCATION_CONSENT_REVOKED);
  }

  public void requirePending(Instant now) {
    requireUploadConsentNotRevoked();
    if (status != MediaUploadStatus.PENDING)
      throw new MediaStateConflictException(MediaStateConflictException.Reason.ALREADY_RECEIVED);
    if (!now.isBefore(expiresAt))
      throw new MediaStateConflictException(MediaStateConflictException.Reason.SESSION_EXPIRED);
  }

  public void begin(Instant now) {
    requirePending(now);
    status = MediaUploadStatus.UPLOADING;
    updatedAt = now;
  }

  public void requireReceiving() {
    requireUploadConsentNotRevoked();
    if (status != MediaUploadStatus.UPLOADING)
      throw new MediaStateConflictException(MediaStateConflictException.Reason.NOT_UPLOADING);
  }

  public void received(StoredUpload upload, Instant now) {
    requireReceiving();
    if (upload.sizeBytes() != declaredSizeBytes)
      throw new InvalidMediaException(InvalidMediaException.Reason.SIZE_MISMATCH);
    receivedSizeBytes = upload.sizeBytes();
    sha256 = upload.sha256();
    status = MediaUploadStatus.PROCESSING;
    updatedAt = now;
  }

  public boolean rejectUpload(Instant now) {
    if (status != MediaUploadStatus.UPLOADING) return false;
    status = MediaUploadStatus.REJECTED;
    failureReason = "UPLOAD_FAILED";
    updatedAt = now;
    return true;
  }

  public void temporaryRemoved(Instant now) {
    if (status != MediaUploadStatus.REJECTED
        && status != MediaUploadStatus.READY
        && status != MediaUploadStatus.DELETING
        && status != MediaUploadStatus.DELETED)
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.INVALID_CLEANUP_STATE);
    temporaryFileDeleted = true;
    updatedAt = now;
  }

  public Optional<MediaLocationCandidate> acceptLocationCandidate(
      Optional<MediaLocationCandidate> candidate) {
    return candidate.filter(
        value ->
            purpose == MediaPurpose.DIARY_ATTACHMENT
                && mediaType == MediaType.IMAGE
                && locationConsent.granted()
                && value.consentRevision() == locationConsent.revision());
  }

  public void validated(VerifiedMedia result, Instant now) {
    validated(result, now, MediaPolicy.defaults());
  }

  public void validated(VerifiedMedia result, Instant now, MediaPolicy policy) {
    if (status != MediaUploadStatus.PROCESSING)
      throw new MediaStateConflictException(MediaStateConflictException.Reason.NOT_PROCESSING);
    if ((mediaType == MediaType.IMAGE) != result.mimeType().startsWith("image/"))
      throw new MediaStateConflictException(MediaStateConflictException.Reason.TYPE_CHANGED);
    verified = result;
    readyAt = now;
    unattachedExpiresAt = now.plus(policy.unattachedTtl());
    status = MediaUploadStatus.READY;
    failureReason = null;
    updatedAt = now;
  }

  public void invalidMedia(String reason, Instant now) {
    if (status != MediaUploadStatus.PROCESSING) return;
    status = MediaUploadStatus.REJECTED;
    failureReason = reason;
    updatedAt = now;
  }

  public void requirePreview(Instant now) {
    if (status != MediaUploadStatus.READY
        || referenceCount != 0
        || !now.isBefore(unattachedExpiresAt))
      throw new MediaStateConflictException(MediaStateConflictException.Reason.PREVIEW_UNAVAILABLE);
  }

  public boolean needsCleanup(Instant now) {
    return needsCleanup(now, MediaPolicy.defaults());
  }

  public boolean needsCleanup(Instant now, MediaPolicy policy) {
    return switch (status) {
      case PENDING -> !now.isBefore(expiresAt);
      case UPLOADING -> !now.isBefore(updatedAt.plus(policy.uploadTimeout()));
      case READY -> referenceCount == 0 && !now.isBefore(unattachedExpiresAt);
      case REJECTED -> true;
      default -> false;
    };
  }

  public void correctReferenceCount(int actualCount) {
    if (status != MediaUploadStatus.READY || actualCount < 0
        || (purpose == MediaPurpose.PET_PROFILE && petId == null && actualCount != 0))
      throw new IllegalStateException("Cannot correct media reference count");
    referenceCount = actualCount;
  }

  public void requestDeletion(Instant now) {
    if (referenceCount != 0)
      throw new MediaStateConflictException(MediaStateConflictException.Reason.FILE_REFERENCED);
    if (status == MediaUploadStatus.DELETING || status == MediaUploadStatus.DELETED) return;
    status = MediaUploadStatus.DELETING;
    updatedAt = now;
  }

  public void deleted(Instant now) {
    if (status != MediaUploadStatus.DELETING)
      throw new MediaStateConflictException(MediaStateConflictException.Reason.NOT_DELETING);
    status = MediaUploadStatus.DELETED;
    temporaryFileDeleted = true;
    deletedAt = now;
    locationConsent = MediaLocationConsent.none();
    updatedAt = now;
  }

  public void deletedKeepingFiles(Instant now) {
    deleted(now);
    filesRetainedAt = now;
  }

  // DELETED가 아니거나 이미 보존 시각이 없으면 상태와 수정 시각을 그대로 둔다.
  public void releaseFileRetention(Instant now) {
    if (status != MediaUploadStatus.DELETED || filesRetainedAt == null) return;
    filesRetainedAt = null;
    updatedAt = now;
  }
}
