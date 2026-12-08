package com.pawmento.diary.adapter.out.access;

import com.pawmento.diary.application.port.in.DiaryLocationSharePreview.Recipient;
import com.pawmento.diary.application.port.out.LoadDiaryLocationShareRecipientsPort;
import com.pawmento.family.application.port.in.ListFamilyQuery;
import com.pawmento.family.application.port.in.ListFamilyUseCase;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class FamilyDiaryLocationShareRecipientsAdapter implements LoadDiaryLocationShareRecipientsPort {
  private final ListFamilyUseCase family;

  @Override
  public List<Recipient> recipients(Long memberId, Long petId) {
    var result = family.list(new ListFamilyQuery(memberId, petId));
    var owner = result.owner();
    return Stream.concat(
            Stream.of(new Recipient(owner.memberId(), owner.nickname(), owner.tag())),
            result.members().stream().map(m -> new Recipient(m.memberId(), m.nickname(), m.tag())))
        .filter(member -> !member.memberId().equals(memberId))
        .toList();
  }
}
