package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class EditDiaryEntryService implements EditDiaryEntryUseCase {
  private final EditDiaryEntryTransaction writer;
  private final DiaryLocationPreparation preparation;
  private final com.pawmento.diary.application.port.out.LocationDisclosureGatePort gate;

  @Override
  @Transactional(propagation = Propagation.NEVER)
  public GetDiaryEntryResult edit(EditDiaryEntryCommand c) {
    return preparation.needsDisclosure(c) ? gate.execute(c.petId(), () -> write(c)) : write(c);
  }

  private GetDiaryEntryResult write(EditDiaryEntryCommand c) {
    var features = preparation.edit(c);
    if (features.expectedLocations() != null) gate.requireHealthy();
    return writer.edit(
        new EditDiaryEntryCommand(
            c.memberId(),
            c.petId(),
            c.diaryId(),
            c.content(),
            c.recordedDate(),
            c.version(),
            features,
            c.titleChange()));
  }
}
