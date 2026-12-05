package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import com.pawmento.diary.domain.DiaryEntry;
import com.pawmento.diary.domain.DiaryListFilter;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetDiarySummaryService implements GetDiarySummaryUseCase {
  static final int LIMIT = 3;
  static final int BATCH = 20;

  private final CheckDiaryPetAccessPort access;
  private final CountDiaryEntriesPort counts;
  private final LoadAttachedDiaryEntriesPort attached;
  private final LoadPastDiaryEntriesPort past;
  private final DiaryAttachmentsPort attachments;
  private final DiaryMediaPort media;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public GetDiarySummaryResult get(GetDiarySummaryQuery query) {
    access.requireAccess(query.memberId(), query.petId());
    Long pet = query.petId();
    LocalDate today = LocalDate.now(clock);
    long count = counts.count(pet, new DiaryListFilter(null, null, null, 0, 1));
    return new GetDiarySummaryResult(pet, today, count, photos(pet), onThisDay(pet, today));
  }

  // 첨부가 있는 다이어리를 묶음으로 읽고, 묶음마다 미디어 정보를 한 번만 물어 사진 있는 기록 3개를 고른다
  private List<GetDiarySummaryResult.Photo> photos(Long pet) {
    var result = new ArrayList<GetDiarySummaryResult.Photo>();
    DiaryEntry last = null;
    while (result.size() < LIMIT) {
      // 지나온 후보를 다시 읽지 않도록 직전 묶음의 마지막 (recordedDate, id) 뒤부터 읽는다
      var batch =
          last == null
              ? attached.attached(pet, null, null, BATCH)
              : attached.attached(pet, last.getRecordedDate(), last.getId(), BATCH);
      var thumbnails = thumbnails(pet, batch);
      for (var entry : batch) {
        var asset = thumbnails.get(entry.getId());
        if (asset == null) continue;
        result.add(
            new GetDiarySummaryResult.Photo(
                entry.getId(), entry.getTitle().value(), entry.getRecordedDate(), asset));
        if (result.size() == LIMIT) break;
      }
      if (batch.size() < BATCH) break;
      last = batch.getLast();
    }
    return result;
  }

  private List<GetDiarySummaryResult.PastDay> onThisDay(Long pet, LocalDate today) {
    var entries = past.onThisDay(pet, today, LIMIT);
    var thumbnails = thumbnails(pet, entries);
    return entries.stream()
        .map(
            entry ->
                new GetDiarySummaryResult.PastDay(
                    entry.getId(),
                    entry.getTitle().value(),
                    entry.getRecordedDate(),
                    today.getYear() - entry.getRecordedDate().getYear(),
                    thumbnails.get(entry.getId())))
        .toList();
  }

  // 다이어리마다 첨부 순서에서 처음 나오는 사용 가능한 이미지(썸네일 있음)를 대표로 고른다
  private Map<Long, Long> thumbnails(Long pet, List<DiaryEntry> entries) {
    if (entries.isEmpty()) return Map.of();
    var links = attachments.findAll(entries.stream().map(DiaryEntry::getId).toList());
    var ids = links.values().stream().flatMap(List::stream).distinct().toList();
    if (ids.isEmpty()) return Map.of();
    var images = new HashSet<Long>();
    for (var attachment : media.metadata(pet, ids))
      if ("IMAGE".equals(attachment.type()) && attachment.available() && attachment.thumbnail())
        images.add(attachment.assetId());
    var result = new HashMap<Long, Long>();
    links.forEach(
        (diary, assets) ->
            assets.stream().filter(images::contains).findFirst().ifPresent(a -> result.put(diary, a)));
    return result;
  }
}
