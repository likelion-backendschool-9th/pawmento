package com.pawmento.media.application.service;

import com.pawmento.media.application.exception.MediaAssetNotFoundException;
import com.pawmento.media.application.exception.MediaThumbnailNotFoundException;
import com.pawmento.media.application.port.in.GetMediaPreviewResult;
import com.pawmento.media.application.port.in.GetReportEvidenceMediaQuery;
import com.pawmento.media.application.port.in.GetReportEvidenceMediaUseCase;
import com.pawmento.media.application.port.out.CheckReportEvidenceAccessPort;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.application.port.out.ReadMediaFilePort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.MediaPurpose;
import com.pawmento.media.domain.MediaUploadStatus;
import com.pawmento.media.domain.exception.MediaStateConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 업로더·가족이 쓰는 GetAttachedMediaService와 따로 둔다. 그쪽 응답은 바꾸지 않는다 (#498-S5)
@Service
@RequiredArgsConstructor
public class GetReportEvidenceMediaService implements GetReportEvidenceMediaUseCase {
  private final CheckReportEvidenceAccessPort reports;
  private final LoadMediaAssetPort load;
  private final ReadMediaFilePort files;

  @Override
  @Transactional(readOnly = true)
  public GetMediaPreviewResult get(GetReportEvidenceMediaQuery q) {
    // 호출자가 먼저 확인했어도 파일을 열기 전 마지막으로 다시 본다. 권한이나 관계가 없으면 자산이 있는지도 알리지 않는다
    if (!reports.canRead(q.memberId(), q.reportId(), q.assetId()))
      throw new MediaAssetNotFoundException();
    var a = load.findById(q.assetId()).orElseThrow(MediaAssetNotFoundException::new);
    if (!readable(a))
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.ATTACHMENT_UNAVAILABLE);
    var v = a.getVerified();
    if (q.thumbnail() && v.thumbnailSizeBytes() == null)
      throw new MediaThumbnailNotFoundException();
    String mime = q.thumbnail() ? "image/jpeg" : v.mimeType();
    // 파일 이름은 커뮤니티 첨부 경로(GetAttachedMediaService)와 같게 만든다
    String ext = mime.equals("image/jpeg") ? "jpg" : "png";
    return new GetMediaPreviewResult(
        "media-" + a.getId() + "." + ext,
        mime,
        q.thumbnail() ? v.thumbnailSizeBytes() : v.sizeBytes(),
        () -> files.open(v.storageKey(), q.thumbnail() ? "thumbnail" : "content"));
  }

  // DELETING은 작업 처리가 돌기 전이라 파일이 있고, 스냅샷이 가리키면 처리가 파일을 보존한다 (#498-R2)
  private static boolean readable(MediaAsset a) {
    var s = a.getStatus();
    return a.getPurpose() == MediaPurpose.COMMUNITY_POST_ATTACHMENT
        && a.getVerified() != null
        && (s == MediaUploadStatus.READY
            || s == MediaUploadStatus.DELETING
            || (s == MediaUploadStatus.DELETED && a.getFilesRetainedAt() != null));
  }
}
