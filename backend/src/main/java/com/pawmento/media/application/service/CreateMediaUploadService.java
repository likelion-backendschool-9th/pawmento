package com.pawmento.media.application.service;

import com.pawmento.media.application.exception.*;
import com.pawmento.media.application.port.in.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CreateMediaUploadService implements CreateMediaUploadUseCase {
  private final CheckMediaPetAccessPort access;
  private final CheckMediaQuotaPort quota;
  private final SaveMediaAssetPort save;
  private final Clock clock;
  private final com.pawmento.media.domain.MediaPolicy policy;

  @Override
  @Transactional
  public GetMediaUploadResult create(CreateMediaUploadCommand c) {
    // 커뮤니티 이미지는 반려동물이 없어 가족 확인을 하지 않는다. petId가 필요한 용도인지는 MediaAsset.create가 본다 (#361-S8)
    if (c.petId() != null) access.requireLockedWriteAccess(c.memberId(), c.petId());
    if (c.petId() != null && MediaPurpose.PET_PROFILE.name().equals(c.purpose()))
      access.requireProfileOwner(c.memberId(), c.petId());
    if (c.locationConsent() && MediaPurpose.DIARY_ATTACHMENT.name().equals(c.purpose()))
      MediaLocationConsent.requireSupportedPolicy(c.locationPolicyVersion());
    if (c.locationConsent()
        && !MediaPurpose.PET_PROFILE.name().equals(c.purpose())
        && !MediaPurpose.DIARY_ATTACHMENT.name().equals(c.purpose()))
      throw new MediaLocationConsentUnavailableException();
    MediaAsset asset =
        MediaAsset.create(
            c.memberId(),
            c.petId(),
            c.purpose(),
            c.filename(),
            c.mimeType(),
            c.sizeBytes(),
            UUID.randomUUID().toString(),
            clock.instant(),
            policy);
    if (c.locationConsent() && asset.getPurpose() == MediaPurpose.DIARY_ATTACHMENT)
      asset.grantLocationConsent(c.locationPolicyVersion(), clock.instant());
    quota.lockMember(c.memberId());
    policy.requireUploadSlot(quota.countOpenUploads(c.memberId(), clock.instant()));
    return GetMediaUploadResult.from(save.save(asset));
  }
}
