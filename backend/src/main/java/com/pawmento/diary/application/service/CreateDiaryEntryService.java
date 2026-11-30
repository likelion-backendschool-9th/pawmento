package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class CreateDiaryEntryService implements CreateDiaryEntryUseCase {
  private final CreateDiaryEntryTransaction writer;
  private final DiaryLocationPreparation preparation;
  private final com.pawmento.diary.application.port.out.LocationDisclosureGatePort gate;

  @Override
  @Transactional(propagation = Propagation.NEVER)
  public GetDiaryEntryResult create(CreateDiaryEntryCommand c) {
    return c.features().location().kind() == DiaryLocationChange.Kind.AUTO
        ? gate.execute(c.petId(), () -> write(c))
        : write(c);
  }

  private GetDiaryEntryResult write(CreateDiaryEntryCommand c) {
    var features = preparation.create(c);
    if (features.expectedLocations() != null) gate.requireHealthy();
    return writer.create(
        new CreateDiaryEntryCommand(
            c.memberId(), c.petId(), c.content(), c.recordedDate(), features, c.title()));
  }
}
