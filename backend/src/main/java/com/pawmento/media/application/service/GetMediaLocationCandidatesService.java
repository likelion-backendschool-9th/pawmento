package com.pawmento.media.application.service;

import com.pawmento.media.application.exception.MediaAssetNotFoundException;
import com.pawmento.media.application.port.in.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetMediaLocationCandidatesService implements GetMediaLocationCandidatesUseCase {
  private final ValidateMediaReferencesUseCase validation;
  private final LoadMediaAssetPort assets;
  private final LoadMediaLocationPort locations;

  @Transactional(readOnly = true)
  public List<MediaPhotoLocation> get(GetMediaLocationCandidatesQuery q) {
    validation.validate(
        new ValidateMediaReferencesCommand(q.memberId(), q.petId(), q.previous(), q.requested()));
    var result = new ArrayList<MediaPhotoLocation>();
    for (Long id : q.requested()) {
      var a = assets.findById(id).orElseThrow(MediaAssetNotFoundException::new);
      if (a.getStatus() != MediaUploadStatus.READY)
        throw new com.pawmento.media.domain.exception.MediaStateConflictException(
            com.pawmento.media.domain.exception.MediaStateConflictException.Reason
                .ATTACHMENT_UNAVAILABLE);
      boolean consent = a.getMediaType() == MediaType.IMAGE && a.getLocationConsent().granted();
      var point =
          consent
              ? locations
                  .findLocation(id)
                  .filter(c -> c.consentRevision() == a.getLocationConsent().revision())
                  .orElse(null)
              : null;
      result.add(
          new MediaPhotoLocation(
              id,
              consent,
              a.getLocationConsent().revision(),
              point == null ? null : point.latitude(),
              point == null ? null : point.longitude(),
              point == null ? null : point.placeName(),
              a.getLocationConsent().grantedAt()));
    }
    return List.copyOf(result);
  }
}
