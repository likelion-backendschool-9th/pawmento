package com.pawmento.diary.adapter.out.media;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.DiaryMediaPort;
import com.pawmento.media.application.port.in.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DiaryMediaAdapter implements DiaryMediaPort {
  private final ChangeMediaReferencesUseCase references;
  private final GetMediaLocationCandidatesUseCase candidates;
  private final ChangeMediaLocationConsentUseCase consents;

  public void requireConsentOwner(Long member, Long pet, Long asset) {
    consents.requireOwner(new ChangeMediaLocationConsentCommand(member, pet, asset));
  }

  public boolean revokeConsent(Long member, Long pet, Long asset) {
    return consents.revoke(new ChangeMediaLocationConsentCommand(member, pet, asset));
  }

  public void cancelRevokedUpload(Long member, Long pet, Long asset) {
    consents.cancelAfterCommit(new ChangeMediaLocationConsentCommand(member, pet, asset));
  }

  public List<DiaryPhotoLocation> locations(
      Long member, Long pet, List<Long> old, List<Long> next) {
    return candidates.get(new GetMediaLocationCandidatesQuery(member, pet, old, next)).stream()
        .map(
            p ->
                new DiaryPhotoLocation(
                    p.assetId(),
                    p.consentedImage(),
                    p.revision(),
                    p.latitude(),
                    p.longitude(),
                    p.placeName(),
                    p.consentGrantedAt()))
        .toList();
  }

  private final LockMediaReferencesUseCase locks;
  private final ValidateMediaReferencesUseCase validation;

  public void validate(Long member, Long pet, List<Long> previous, List<Long> requested) {
    validation.validate(new ValidateMediaReferencesCommand(member, pet, previous, requested));
  }

  public void lock(Long member, Long pet, List<Long> previous, List<Long> requested) {
    locks.lock(
        new LockMediaReferencesCommand(member, pet, previous, requested, "DIARY_ATTACHMENT"));
  }

  private final LoadMediaAttachmentsUseCase attachments;
  private final GetAttachedMediaUseCase files;

  public void change(Long member, Long pet, List<Long> old, List<Long> next) {
    references.change(new ChangeMediaReferencesCommand(member, pet, old, next));
  }

  public List<DiaryAttachment> metadata(Long pet, List<Long> ids) {
    return attachments.load(new LoadMediaAttachmentsQuery(pet, ids)).stream()
        .map(
            m ->
                new DiaryAttachment(
                    m.assetId(),
                    m.type(),
                    m.mimeType(),
                    m.sizeBytes(),
                    m.durationMs(),
                    m.width(),
                    m.height(),
                    m.thumbnail(),
                    m.available()))
        .toList();
  }

  public GetDiaryFileResult file(Long pet, Long id, boolean thumbnail) {
    var r = files.get(new GetAttachedMediaQuery(pet, id, thumbnail));
    return new GetDiaryFileResult(r.filename(), r.mimeType(), r.sizeBytes(), r.content());
  }
}
