package com.pawmento.media.adapter.out.access;

import com.pawmento.community.application.port.in.HasPostAttachmentUseCase;
import com.pawmento.diary.application.port.in.HasDiaryAttachmentQuery;
import com.pawmento.diary.application.port.in.HasDiaryAttachmentUseCase;
import com.pawmento.media.application.port.out.CountMediaReferencesPort;
import com.pawmento.media.application.port.out.InspectMediaReferencesPort;
import com.pawmento.media.application.port.out.InspectPetProfileReferencePort;
import com.pawmento.media.application.port.out.InspectReportSnapshotPort;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.domain.MediaPurpose;
import com.pawmento.member.application.port.in.HasFeedProfilePhotoUseCase;
import com.pawmento.pet.application.port.in.HasPetProfilePhotoUseCase;
import com.pawmento.question.application.port.in.HasQuestionAttachmentQuery;
import com.pawmento.question.application.port.in.HasQuestionAttachmentUseCase;
import com.pawmento.report.application.port.in.HasReportSnapshotAttachmentUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaReferenceAdapter
    implements CountMediaReferencesPort, InspectMediaReferencesPort, InspectPetProfileReferencePort, InspectReportSnapshotPort {
  private final LoadMediaAssetPort load;
  private final HasPostAttachmentUseCase posts;
  private final HasDiaryAttachmentUseCase diary;
  private final HasQuestionAttachmentUseCase question;
  private final HasPetProfilePhotoUseCase petPhotos;
  private final HasReportSnapshotAttachmentUseCase reportSnapshots;
  private final HasFeedProfilePhotoUseCase memberPhotos;

  @Override
  public boolean isReferenced(Long id) {
    return diary.exists(new HasDiaryAttachmentQuery(id))
        || question.exists(new HasQuestionAttachmentQuery(id))
        || petPhotos.exists(id)
        || posts.exists(id)
        || memberPhotos.exists(id)
        || load.findById(id).map(a -> a.getReferenceCount() != 0).orElse(true);
  }

  @Override
  public long count(Long assetId, MediaPurpose purpose) {
    return switch (purpose) {
      case DIARY_ATTACHMENT -> diary.countByAssetId(assetId);
      case QUESTION_ANSWER_ATTACHMENT -> question.countByAssetId(assetId);
      case PET_PROFILE -> petPhotos.countByProfilePhotoAssetId(assetId);
      case COMMUNITY_POST_ATTACHMENT -> posts.countByAssetId(assetId);
      case MEMBER_PROFILE -> memberPhotos.countByAssetId(assetId);
    };
  }

  @Override
  public boolean isLinked(Long petId, Long assetId) {
    return petPhotos.existsForPet(petId, assetId);
  }

  @Override
  public boolean isInReportSnapshot(Long assetId) {
    return reportSnapshots.exists(assetId);
  }
}
