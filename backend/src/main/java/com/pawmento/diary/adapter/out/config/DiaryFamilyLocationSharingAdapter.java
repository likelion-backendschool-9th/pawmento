package com.pawmento.diary.adapter.out.config;

import com.pawmento.diary.application.port.out.CheckDiaryFamilyLocationSharingPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 서비스가 설정을 직접 읽지 않도록 가족 위치 공유 스위치를 출력 포트로 넘긴다. 꺼져 있으면 가족에게 남의 위치를 보이지 않는다 */
@Component
class DiaryFamilyLocationSharingAdapter implements CheckDiaryFamilyLocationSharingPort {
  private final boolean enabled;

  DiaryFamilyLocationSharingAdapter(
      @Value("${pawmento.location.family-sharing-enabled:false}") boolean enabled) {
    this.enabled = enabled;
  }

  @Override
  public boolean enabled() {
    return enabled;
  }
}
