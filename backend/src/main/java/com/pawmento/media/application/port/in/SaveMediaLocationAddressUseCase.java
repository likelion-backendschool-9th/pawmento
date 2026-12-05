package com.pawmento.media.application.port.in;

// 사진 위치 후보에 찾은 주소를 비공개로 보관한다. 부르는 도메인이 반려동물 접근과 회원 동의를 확인한 뒤 부른다 (#678-R3)
public interface SaveMediaLocationAddressUseCase {
  void save(SaveMediaLocationAddressCommand command);
}
