package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import java.util.Objects;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListDiaryLocationErasureTargetsService implements ListDiaryLocationErasureTargetsUseCase {
  private final DiaryLocationErasurePort rows;
  private final DiaryMapPort map;

  @Override
  @Transactional(readOnly = true)
  public DiaryLocationErasurePage list(ListDiaryLocationErasureTargetsQuery q) {
    var ids = new TreeSet<>(rows.findIds(q.authorId(), q.sourceAssetId(), q.afterDiaryId(), q.limit()));
    ids.addAll(map.erasureIds(q.authorId(), q.sourceAssetId(), q.afterDiaryId(), q.limit()));
    // 각 저장소의 첫 limit개를 합친 뒤 자르므로 한쪽의 뒤쪽 후보를 건너뛰지 않는다.
    var pageIds = ids.stream().limit(q.limit()).toList();
    var targets = new ArrayList<DiaryLocationErasureTarget>();
    var unresolved = new ArrayList<DiaryLocationErasureConflict>();
    for (var id : pageIds) snapshot(q, id, targets, unresolved);
    return new DiaryLocationErasurePage(
        targets, unresolved, pageIds.isEmpty() ? q.afterDiaryId() : pageIds.getLast(), pageIds.size() == q.limit());
  }

  private void snapshot(ListDiaryLocationErasureTargetsQuery q, Long id,
      List<DiaryLocationErasureTarget> targets, List<DiaryLocationErasureConflict> unresolved) {
    var row = rows.inspectForErasure(id).orElse(null);
    var pin = map.find(id).orElse(null);
    // 본인 원본이면 손상된 핀도 지운다. 핀만 대상인 경우 타인의 독립 원본을 추정 삭제하지 않는다.
    boolean originalMatches = row != null && (q.authorId() != null
        ? Objects.equals(q.authorId(), row.createdBy())
        : Objects.equals(q.sourceAssetId(), row.sourceAssetId()));
    // 후보 ID 조회 후 핀이 다른 작성자/사진으로 정정됐을 수 있다. 최신 상세로 범위를 다시 확인한다.
    boolean pinMatches = pin != null && (q.authorId() != null
        ? Objects.equals(q.authorId(), pin.createdBy())
        : Objects.equals(q.sourceAssetId(), pin.sourceAssetId()));
    if (!originalMatches && !pinMatches) return;
    // 아직 원본이 이관되지 않은 사진 위치는 핀의 출처로 대상을 확인한다.
    boolean legacyPhoto = row != null && row.legacy() && q.sourceAssetId() != null
        && pinMatches;
    if (row != null && row.hasLocation() && !originalMatches && !legacyPhoto) {
      unresolved.add(new DiaryLocationErasureConflict(id, DiaryLocationErasureConflict.Reason.SCOPE_CONFLICT));
      return;
    }
    if (row != null || pin != null) targets.add(new DiaryLocationErasureTarget(
        id, row == null ? null : row.version(), pin == null ? null : pin.rowId(),
        pin == null ? null : pin.revision(), pin == null ? null : pin.mutationVersion()));
  }
}
