package com.pawmento.postcard.adapter.out.diary;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.exception.DiaryEntryNotFoundException;
import com.pawmento.postcard.adapter.out.storage.PostcardThumbnail;
import com.pawmento.postcard.application.port.out.LoadPostcardSourcePort;
import com.pawmento.postcard.application.port.out.PostcardSource;
import com.pawmento.postcard.domain.PostcardSourceKind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DiaryPostcardSourceAdapter implements LoadPostcardSourcePort {
  private final GetDiaryEntryUseCase diaries;
  private final GetDiaryFileUseCase files;

  @Override
  public PostcardSourceKind kind() {
    return PostcardSourceKind.DIARY;
  }

  @Override
  public PostcardSource load(Long memberId, Long petId, Long sourceId) {
    var entry = diaries.get(new GetDiaryEntryQuery(memberId, petId, sourceId));
    // 엽서는 본인이 쓴 기록으로만 만든다. 다른 가족이 쓴 일기는 없는 일기처럼 404다 (#526, 개인정보)
    if (!memberId.equals(entry.createdBy())) throw new DiaryEntryNotFoundException();
    // 첨부 순서에서 열 수 있는(썸네일이 있는) 첫 사진 한 장만 쓴다. 음성은 쓰지 않는다.
    Long photo =
        entry.attachments().stream()
            .filter(a -> "IMAGE".equals(a.type()) && a.available() && a.thumbnail())
            .map(a -> a.assetId())
            .findFirst()
            .orElse(null);
    return new PostcardSource(null, entry.content(), photo);
  }

  // 원본 대신 media 썸네일(최대 512px JPEG, EXIF 제거)을 보낸다.
  @Override
  public byte[] photo(
      Long memberId, Long petId, Long sourceId, Long assetId) {
    var file = files.get(new GetDiaryFileQuery(memberId, petId, sourceId, assetId, true));
    return PostcardThumbnail.read(file.content().get());
  }
}
