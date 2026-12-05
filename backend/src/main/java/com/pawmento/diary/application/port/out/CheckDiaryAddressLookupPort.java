package com.pawmento.diary.application.port.out;

// 후보 조회에서 사진의 대표 촬영 위치를 네이버 주소 변환에 보내도 되는지 확인한다 (#678-R9)
public interface CheckDiaryAddressLookupPort {

  // 주소 조회 스위치(pawmento.diary.candidate-address.enabled). 꺼져 있으면 보내지도 보관하지도 않는다
  boolean enabled();

  // 회원이 지금 버전의 위치정보 이용약관에 동의했는지. 잠그지 않고 막지 않는다
  boolean consented(Long memberId);
}
