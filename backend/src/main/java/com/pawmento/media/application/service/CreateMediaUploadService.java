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
  private final LoadUploaderLocationConsentPort uploaderConsent;

  @Override
  @Transactional
  public GetMediaUploadResult create(CreateMediaUploadCommand c) {
    // 대상이 있는 업로드만 반려동물 권한을 확인한다. petId 조건은 MediaAsset에서 검증한다.
    if (c.petId() != null) access.requireLockedWriteAccess(c.memberId(), c.petId());
    if (c.petId() != null && MediaPurpose.PET_PROFILE.name().equals(c.purpose()))
      access.requireProfileOwner(c.memberId(), c.petId());
    // 화면이 사진별 동의를 보냈으면 지금처럼 그 값을 따른다. 보내지 않았으면 아래에서 회원 동의로 정한다 (#678-R1)
    boolean clientConsent = Boolean.TRUE.equals(c.locationConsent());
    if (clientConsent && MediaPurpose.DIARY_ATTACHMENT.name().equals(c.purpose()))
      MediaLocationConsent.requireSupportedPolicy(c.locationPolicyVersion());
    if (clientConsent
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
    if (clientConsent && asset.getPurpose() == MediaPurpose.DIARY_ATTACHMENT)
      asset.grantLocationConsent(c.locationPolicyVersion(), clock.instant());
    if (c.locationConsent() == null
        && asset.getPurpose() == MediaPurpose.DIARY_ATTACHMENT
        && asset.getMediaType() == MediaType.IMAGE) {
      var member = uploaderConsent.load(c.memberId());
      if (member.consented())
        asset.grantLocationConsent(
            MediaLocationConsent.memberPolicy(member.termsVersion()), clock.instant());
    }
    quota.lockMember(c.memberId());
    policy.requireUploadSlot(quota.countOpenUploads(c.memberId(), clock.instant()));
    return GetMediaUploadResult.from(save.save(asset));
  }
}
