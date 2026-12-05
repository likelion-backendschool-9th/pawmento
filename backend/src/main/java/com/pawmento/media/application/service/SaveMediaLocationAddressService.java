package com.pawmento.media.application.service;

import com.pawmento.media.application.port.in.SaveMediaLocationAddressCommand;
import com.pawmento.media.application.port.in.SaveMediaLocationAddressUseCase;
import com.pawmento.media.application.port.out.SaveMediaLocationAddressPort;
import com.pawmento.media.domain.MediaLocationCandidate;
import com.pawmento.media.domain.exception.InvalidMediaStateException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 주소를 찾는 사이 철회되거나 다른 요청이 먼저 넣었으면 저장하지 않는다. 다음 조회가 다시 찾거나 넣은 값을 쓴다 (#678-R3)
@Service
@RequiredArgsConstructor
public class SaveMediaLocationAddressService implements SaveMediaLocationAddressUseCase {
  private final SaveMediaLocationAddressPort addresses;

  @Override
  @Transactional
  public void save(SaveMediaLocationAddressCommand c) {
    if (c.placeName() == null
        || c.placeName().isBlank()
        || c.placeName().length() > MediaLocationCandidate.MAX_PLACE_NAME_LENGTH)
      throw new InvalidMediaStateException();
    addresses.saveAddress(c.assetId(), c.consentRevision(), c.placeName());
  }
}
