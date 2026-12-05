package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetDiaryMemoryService implements GetDiaryMemoryUseCase {
  private final CheckDiaryPetAccessPort access;
  private final LoadDiaryEntryPort load;
  private final DiaryResults results;

  @Override
  @Transactional(readOnly = true)
  public Optional<GetDiaryMemoryResult> get(GetDiaryMemoryQuery query) {
    access.requireAccess(query.memberId(), query.petId());
    return load.findById(query.diaryId())
        .filter(entry -> entry.getPetId().equals(query.petId()))
        .map(entry -> memory(results.one(entry, query.memberId())));
  }

  // 작성자 이름은 상세와 같이 탈퇴한 작성자를 가린 값을 쓴다
  private static GetDiaryMemoryResult memory(GetDiaryEntryResult entry) {
    var attachments =
        entry.attachments().stream()
            .filter(Objects::nonNull)
            .filter(DiaryAttachment::available)
            .toList();
    Long thumbnail =
        attachments.stream()
            .filter(a -> "IMAGE".equals(a.type()) && a.thumbnail())
            .map(DiaryAttachment::assetId)
            .findFirst()
            .orElse(null);
    return new GetDiaryMemoryResult(
        entry.diaryId(),
        entry.title(),
        entry.content(),
        entry.author().displayName(),
        entry.recordedDate(),
        thumbnail,
        attachments.stream().anyMatch(a -> "AUDIO".equals(a.type())));
  }
}
