package com.pawmento.media.application.port.out;

public interface SaveMediaLocationAddressPort {
  // 같은 동의 차수의 후보 행에 주소가 아직 없을 때만 넣는다. 넣었으면 true
  boolean saveAddress(Long assetId, long consentRevision, String placeName);
}
