package com.pawmento.diary.application.service;

import com.pawmento.diary.application.exception.DiaryVersionConflictException;
import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import java.time.Clock;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EraseDiaryLocationService implements EraseDiaryLocationUseCase {
  private final DiaryLocationErasurePort rows;
  private final DiaryMapPort map;
  private final DiaryLocationWriteProofPort writeProofs;
  private final Clock clock;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Result erase(DiaryLocationErasureTarget target) {
    // 일반 일기 쓰기와 같은 행 → 지도 잠금 순서. 제목/위치가 손상된 옛 행도 도메인 복원 없이 파기한다.
    var row = rows.lockForErasure(target.diaryId()).orElse(null);
    var pin = map.find(target.diaryId()).orElse(null);
    if ((row == null || !row.hasLocation()) && pin == null) return Result.ALREADY_EMPTY;
    if (!Objects.equals(target.diaryVersion(), row == null ? null : row.version())
        || !Objects.equals(target.pinRowId(), pin == null ? null : pin.rowId())
        || !Objects.equals(target.pinRevision(), pin == null ? null : pin.revision())
        || !Objects.equals(target.pinMutationVersion(), pin == null ? null : pin.mutationVersion())) return Result.STALE;
    long nextVersion = row == null ? 0 : DiaryLocationManager.next(row.version());
    if (row != null) rows.clear(row.diaryId(), row.version(), clock.instant());
    // 핀이 없다고 관측한 경우도 지도 게이트 안에서 확인해 새 핀의 동시 삽입을 놓치지 않는다.
    var result = map.reconcile(target.diaryId(),
        row == null ? pin.petId() : row.petId(), row == null ? pin.createdBy() : row.createdBy(),
        nextVersion, pin, null);
    // 조회 뒤 지도 잠금을 기다리는 사이 핀이 바뀌면 원본 변경도 롤백한다.
    if (result == DiaryMapPort.Result.STALE) throw new DiaryVersionConflictException();
    if (row != null) writeProofs.clear(row.diaryId());
    return Result.ERASED;
  }
}
