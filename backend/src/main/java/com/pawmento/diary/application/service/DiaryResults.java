package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import com.pawmento.diary.domain.DiaryEntry;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DiaryResults {
  private final DiaryAttachmentsPort attachments;
  private final DiaryMediaPort media;
  private final LoadWithdrawnDiaryAuthorsPort withdrawnAuthors;
  private final ListSharedDiaryLocationIdsUseCase familyLocationSharing;
  private final LoadRevokingDiaryAuthorsPort revokingAuthors;

  public GetDiaryEntryResult one(DiaryEntry entry) {
    return many(entry.getPetId(), List.of(entry), entry.getCreatedBy()).getFirst();
  }

  public GetDiaryEntryResult one(DiaryEntry entry, Long requester) {
    return many(entry.getPetId(), List.of(entry), requester).getFirst();
  }

  public List<GetDiaryEntryResult> many(Long pet, List<DiaryEntry> entries, Long requester) {
    var links = attachments.findAll(entries.stream().map(DiaryEntry::getId).toList());
    var ids = links.values().stream().flatMap(List::stream).distinct().toList();
    var meta =
        ids.isEmpty()
            ? Map.<Long, DiaryAttachment>of()
            : media.metadata(pet, ids).stream()
                .collect(Collectors.toMap(DiaryAttachment::assetId, Function.identity()));
    Set<Long> shared = familyLocationSharing.list(new ListSharedDiaryLocationIdsQuery(
        requester, pet, entries.stream().filter(e -> !e.getCreatedBy().equals(requester))
            .map(DiaryEntry::getId).toList()));
    // 작성자 중 탈퇴한 사람을 한 번에 묻는다. 저장된 이름은 그대로 두고 보여 줄 때만 가린다 (#155-R7)
    Set<Long> withdrawn =
        withdrawnAuthors.findWithdrawn(entries.stream().map(DiaryEntry::getCreatedBy).toList());
    // 위치가 있는 기록의 작성자만 전체 철회 상태를 묻는다 (#776)
    Set<Long> revoking =
        revokingAuthors.findRevoking(
            entries.stream()
                .filter(e -> e.getLocationIntent() != null)
                .map(DiaryEntry::getCreatedBy)
                .toList());
    return entries.stream()
        .map(
            e ->
                GetDiaryEntryResult.from(
                    e,
                    links.getOrDefault(e.getId(), List.of()).stream().map(meta::get).toList(),
                    requester,
                    shared.contains(e.getId()),
                    withdrawn.contains(e.getCreatedBy()),
                    revoking.contains(e.getCreatedBy())))
        .toList();
  }
}
