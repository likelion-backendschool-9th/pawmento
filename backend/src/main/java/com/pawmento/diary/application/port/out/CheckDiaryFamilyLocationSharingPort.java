package com.pawmento.diary.application.port.out;

public interface CheckDiaryFamilyLocationSharingPort {
  // 가족 위치 공유 스위치(pawmento.location.family-sharing-enabled)가 켜져 있는지. 지도 핀 조회와 같은 값이다
  boolean enabled();
}
