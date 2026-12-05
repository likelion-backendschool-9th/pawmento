package com.pawmento.diary.adapter.out.media;

import com.pawmento.diary.application.port.out.SaveDiaryPhotoAddressPort;
import com.pawmento.media.application.port.in.SaveMediaLocationAddressCommand;
import com.pawmento.media.application.port.in.SaveMediaLocationAddressUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DiaryPhotoAddressAdapter implements SaveDiaryPhotoAddressPort {
  private final SaveMediaLocationAddressUseCase saveMediaLocationAddressUseCase;

  @Override
  public void saveAddress(Long assetId, long consentRevision, String placeName) {
    saveMediaLocationAddressUseCase.save(
        new SaveMediaLocationAddressCommand(assetId, consentRevision, placeName));
  }
}
