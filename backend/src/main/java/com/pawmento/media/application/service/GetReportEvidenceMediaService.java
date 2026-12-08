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
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicReference;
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
    var a = check(q);
    var v = a.getVerified();
    String mime = q.thumbnail() ? "image/jpeg" : v.mimeType();
    // 파일 이름은 커뮤니티 첨부 경로(GetAttachedMediaService)와 같게 만든다
    String ext = mime.equals("image/jpeg") ? "jpg" : "png";
    // 검사를 통과한 이 자리에서 파일을 연다. 열기를 응답을 쓸 때로 미루면 그사이 권한 회수나 보관본 정리를 다시 보지 않고
    // 파일을 읽게 된다. 검사에 실패하면 위에서 예외라 파일을 열지 않는다. 받은 쪽은 스트림을 닫아야 한다.
    // 응답이 스트림을 다시 달라고 하면(Range 요청 등) 같은 검사를 다시 한 뒤에 연다 (PR #1021 리뷰)
    var opened = new AtomicReference<InputStream>(open(a, q));
    return new GetMediaPreviewResult(
        "media-" + a.getId() + "." + ext,
        mime,
        q.thumbnail() ? v.thumbnailSizeBytes() : v.sizeBytes(),
        () -> {
          InputStream first = opened.getAndSet(null);
          return first != null ? first : open(check(q), q);
        });
  }

  // 호출자가 먼저 확인했어도 파일을 열기 전 마지막으로 다시 본다. 권한이나 관계가 없으면 자산이 있는지도 알리지 않는다.
  // report는 관리자 역할을 회원 엔티티가 아니라 값 조회로 읽고(GetCurrentMemberRoleUseCase), 신고·이미지 관계도 값 조회로 본다.
  // 그래서 같은 요청에서 먼저 읽어 둔 회원 엔티티(요청 영속성 컨텍스트)와 상관없이 지금 DB 값으로 확인한다 (PR #1021 리뷰)
  private MediaAsset check(GetReportEvidenceMediaQuery q) {
    if (!reports.canRead(q.memberId(), q.reportId(), q.assetId()))
      throw new MediaAssetNotFoundException();
    var a = load.findById(q.assetId()).orElseThrow(MediaAssetNotFoundException::new);
    if (!readable(a))
      throw new MediaStateConflictException(
          MediaStateConflictException.Reason.ATTACHMENT_UNAVAILABLE);
    if (q.thumbnail() && a.getVerified().thumbnailSizeBytes() == null)
      throw new MediaThumbnailNotFoundException();
    return a;
  }

  private InputStream open(MediaAsset a, GetReportEvidenceMediaQuery q) {
    return files.open(a.getVerified().storageKey(), q.thumbnail() ? "thumbnail" : "content");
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
