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
  private final FindDiaryIdsPort find;
  private final LoadDiaryEntryPort load;
  private final DiaryAttachmentsPort attachments;
  private final DiaryMediaPort media;
  private final DeleteDiaryEntryPort deletion;
  private final DiaryLocationManager location;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteWrittenBy(Long memberId) {
    find.idsWrittenBy(memberId).forEach(this::purge);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteOfPet(Long petId) {
    find.idsOfPet(petId).forEach(this::purge);
  }

  // DeleteDiaryEntryService와 같은 순서로 지운다. 권한·버전 확인 대신 잠근 행의 현재 버전을 쓴다.
  // 첨부 참조는 작성자 이름으로 푼다. 이미 연결된 첨부는 올린 사람을 다시 확인하지 않는다(MediaReferenceOwnership)
  private void purge(Long id) {
    var entry = load.findForUpdate(id).orElse(null);
    if (entry == null) return; // 찾은 뒤 잠그기 전에 이미 지워졌다
    var observed = location.observe(entry);
    var previous = attachments.find(id);
    media.lock(entry.getCreatedBy(), entry.getPetId(), previous, List.of());
    deletion.delete(id, entry.getVersion());
    media.change(entry.getCreatedBy(), entry.getPetId(), previous, List.of());
    location.deleted(entry, observed);
  }
}
