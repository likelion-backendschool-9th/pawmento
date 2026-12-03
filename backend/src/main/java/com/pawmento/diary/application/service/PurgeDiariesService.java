package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PurgeDiariesService implements PurgeDiariesUseCase {
  private final DiaryPurgePort purge;
  private final LoadDiaryEntryPort load;
  private final DiaryAttachmentsPort attachments;
  private final DiaryMediaPort media;
  private final DeleteDiaryEntryPort deletion;
  private final DiaryLocationManager location;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteWrittenBy(Long memberId) {
    purge.idsWrittenBy(memberId).forEach(this::purge);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteOfPet(Long petId) {
    purge.idsOfPet(petId).forEach(this::purge);
  }

  // DeleteDiaryEntryService와 같은 순서(행 잠금 → 첨부 잠금 → 행 삭제 → 참조 해제 → 핀 삭제)로 지운다.
  // 도메인으로 복원하지 않고 잠근 행의 값만 쓴다. 위치·제목이 어긋난 옛 다이어리도 멈추지 않고 지운다 (#540 리뷰).
  // 첨부 참조는 작성자 이름으로 푼다. 이미 연결된 첨부는 올린 사람을 다시 확인하지 않는다(MediaReferenceOwnership)
  private void purge(Long id) {
    var target = purge.lockForPurge(id).orElse(null);
    if (target == null) return; // 찾은 뒤 잠그기 전에 이미 지워졌다
    var previous = attachments.find(id);
    media.lock(target.createdBy(), target.petId(), previous, List.of());
    deletion.delete(id, target.version());
    media.change(target.createdBy(), target.petId(), previous, List.of());
    location.purged(id, target.petId(), target.createdBy(), target.version());
  }
}
