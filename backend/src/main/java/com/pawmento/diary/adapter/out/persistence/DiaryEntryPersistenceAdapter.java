package com.pawmento.diary.adapter.out.persistence;

import com.pawmento.diary.application.exception.*;
import com.pawmento.diary.application.port.out.*;
import com.pawmento.diary.domain.DiaryEntry;
import com.pawmento.diary.domain.DiaryListFilter;
import com.pawmento.diary.domain.DiaryLocationIntent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class DiaryEntryPersistenceAdapter
    implements LoadDiaryEntryPort,
        SaveDiaryEntryPort,
        DeleteDiaryEntryPort,
        ExistsDiaryEntriesPort,
        LoadDiaryEntriesPort,
        CountDiaryEntriesPort,
        LoadDiaryCalendarPort,
        LoadAttachedDiaryEntriesPort,
        LoadDiaryEntryIdsPort,
        LoadDiaryAuthorsPort,
        LoadFirstDiaryTimesPort,
        DiaryAttachmentsPort,
        DiaryPurgePort,
        DiaryLocationErasurePort {
  private final DiaryEntryJpaRepository rows;
  private final DiaryAttachmentJpaRepository attachmentRows;
  @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;

  public Optional<DiaryEntry> findForUpdate(Long id) {
    try {
      return read(
          () ->
              rows.findForUpdate(id)
                  .map(
                      row -> {
                        entityManager.refresh(
                            row, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
                        return row.toDomain();
                      }));
    } catch (org.springframework.dao.OptimisticLockingFailureException
        | jakarta.persistence.OptimisticLockException failure) {
      throw new DiaryVersionConflictException(failure);
    }
  }

  public Optional<DiaryEntry> findById(Long id) {
    return rows.findById(id).map(DiaryEntryJpaEntity::toDomain);
  }

  public List<Long> autoLinkedDiaryIds(Long petId, Long assetId) {
    return read(() -> attachmentRows.autoLinkedDiaryIds(petId, assetId));
  }

  public List<Long> idsWrittenBy(Long memberId) {
    return rows.findIdsByCreatedBy(memberId);
  }

  public List<Long> idsOfPet(Long petId) {
    return rows.findIdsByPetId(petId);
  }

  @Override
  public List<Long> entryIds(Long petId) {
    return read(() -> rows.findIdsByPetId(petId));
  }

  public List<Long> authorsCreatedBetween(Instant from, Instant toExclusive) {
    return read(() -> rows.findAuthorsCreatedBetween(from, toExclusive));
  }

  public Map<Long, Instant> firstCreatedAt(List<Long> memberIds) {
    return read(
        () -> {
          var times = new HashMap<Long, Instant>();
          for (var row : rows.findFirstSaves(memberIds))
            times.put(row.getMemberId(), row.getFirstSavedAt());
          return times;
        });
  }

  // 도메인으로 복원하지 않고 잠근 행에서 삭제에 필요한 값만 읽는다. 위치·제목이 어긋난 옛 데이터도 지울 수 있다 (#540 리뷰)
  public Optional<DiaryPurgePort.Target> lockForPurge(Long id) {
    return read(
        () ->
            rows.findForUpdate(id)
                .map(
                    row -> {
                      entityManager.refresh(row, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
                      return new DiaryPurgePort.Target(
                          row.getId(), row.getPetId(), row.getCreatedBy(), row.getVersion());
                    }));
  }

  public List<Long> findIds(Long authorId, Long assetId, long afterId, int limit) {
    return read(() -> rows.findLocationErasureIds(authorId, assetId, afterId,
        org.springframework.data.domain.PageRequest.of(0, limit)));
  }

  public Optional<DiaryLocationErasurePort.Row> inspectForErasure(Long id) {
    return read(() -> rows.findById(id).map(DiaryEntryPersistenceAdapter::erasureRow));
  }

  public Optional<DiaryLocationErasurePort.Row> lockForErasure(Long id) {
    return read(() -> rows.findForUpdate(id).map(row -> {
      entityManager.refresh(row, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
      return erasureRow(row);
    }));
  }

  public void clear(Long id, Long version, java.time.Instant now) {
    if (rows.clearLocation(id, version, now, DiaryLocationIntent.Mode.NONE) != 1)
      throw new DiaryVersionConflictException();
  }

  private static DiaryLocationErasurePort.Row erasureRow(DiaryEntryJpaEntity row) {
    boolean hasLocation = row.getLocationMode() != DiaryLocationIntent.Mode.NONE
        || row.getLocationLatitude() != null || row.getLocationLongitude() != null
        || row.getLocationPlaceName() != null || row.getLocationSourceAssetId() != null
        || row.getLocationConsentRevision() != null;
    return new DiaryLocationErasurePort.Row(row.getId(), row.getPetId(), row.getCreatedBy(), row.getVersion(), row.getLocationSourceAssetId(),
        row.getLocationMode() == null && row.getLocationLatitude() == null
            && row.getLocationLongitude() == null && row.getLocationPlaceName() == null
            && row.getLocationSourceAssetId() == null && row.getLocationConsentRevision() == null,
        hasLocation);
  }

  public boolean existsByPetId(Long petId) {
    return rows.existsByPetId(petId);
  }

  public DiaryEntry save(DiaryEntry e) {
    if (e.getId() == null) {
      try {
        return rows.saveAndFlush(DiaryEntryJpaEntity.from(e)).toDomain();
      } catch (DataIntegrityViolationException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause())
          if (cause instanceof PSQLException sql
              && sql.getServerErrorMessage() != null
              && "fk_diary_entries_pet".equals(sql.getServerErrorMessage().getConstraint())
              && "23503".equals(sql.getSQLState())) throw new DiaryPetNotFoundException(failure);
        throw failure;
      }
    }
    var location = e.getLocationIntent();
    if (rows.updateVersion(
            e.getId(),
            e.getVersion(),
            e.getContent(),
            e.getTitle().value(),
            e.getRecordedDate(),
            e.getUpdatedAt(),
            location == null ? null : location.mode(),
            location == null ? null : location.latitude(),
            location == null ? null : location.longitude(),
            location == null ? null : location.placeName(),
            location == null ? null : location.sourceAssetId(),
            location == null ? null : location.consentRevision())
        != 1) throw new DiaryVersionConflictException();
    return DiaryEntry.restore(
        e.getId(),
        e.getPetId(),
        e.getCreatedBy(),
        e.getContent(),
        e.getRecordedDate(),
        e.getCreatedAt(),
        e.getUpdatedAt(),
        e.getVersion() + 1,
        e.getLocationIntent(),
        e.getAuthorName(),
        e.getTitle());
  }

  public void delete(Long id, Long version) {
    if (rows.deleteVersion(id, version) != 1) throw new DiaryVersionConflictException();
  }

  @Override
  public List<DiaryEntry> entries(Long petId, DiaryListFilter filter) {
    return read(
        () ->
            rows
                .findPage(
                    petId,
                    filter.fromDate(),
                    filter.toDate(),
                    filter.authorMemberId(),
                    filter.size(),
                    filter.offset())
                .stream()
                .map(DiaryEntryJpaEntity::toDomain)
                .toList());
  }

  @Override
  public long count(Long petId, DiaryListFilter filter) {
    return read(
        () ->
            rows.countEntries(petId, filter.fromDate(), filter.toDate(), filter.authorMemberId()));
  }

  @Override
  public List<DiaryDayCount> days(Long petId, LocalDate from, LocalDate before) {
    return read(
        () ->
            rows.countDays(petId, from, before).stream()
                .map(day -> new DiaryDayCount(day.getDate(), day.getTotal()))
                .toList());
  }

  @Override
  public List<DiaryEntry> attached(Long petId, LocalDate beforeDate, Long beforeId, int limit) {
    return read(
        () ->
            rows.findAttached(petId, beforeDate, beforeId, limit).stream()
                .map(DiaryEntryJpaEntity::toDomain)
                .toList());
  }

  public Map<Long, List<Long>> findAll(List<Long> ids) {
    if (ids.isEmpty()) return Map.of();
    return read(
        () -> {
          Map<Long, List<Long>> result = new HashMap<>();
          for (var row : attachmentRows.findForParents(ids))
            result
                .computeIfAbsent(row.getId().getDiaryId(), k -> new ArrayList<>())
                .add(row.getId().getAssetId());
          return result;
        });
  }

  @Transactional
  public void replace(Long id, List<Long> assets) {
    read(
        () -> {
          // Remove managed links and flush before inserting reused composite IDs/order slots.
          // Bulk delete would leave previously loaded link entities stale in this transaction.
          attachmentRows.deleteById_DiaryId(id);
          attachmentRows.flush();
          attachmentRows.saveAllAndFlush(
              IntStream.range(0, assets.size())
                  .mapToObj(i -> DiaryAttachmentJpaEntity.from(id, assets.get(i), i))
                  .toList());
          return null;
        });
  }

  public boolean existsByAssetId(Long id) {
    return read(() -> attachmentRows.existsById_AssetId(id));
  }

  @Override
  public long countByAssetId(Long id) {
    return read(() -> attachmentRows.countById_AssetId(id));
  }

  private static <T> T read(Supplier<T> query) {
    try {
      return query.get();
    } catch (DataAccessResourceFailureException | TransientDataAccessResourceException failure) {
      throw new DiaryPersistenceUnavailableException(failure);
    }
  }
}
