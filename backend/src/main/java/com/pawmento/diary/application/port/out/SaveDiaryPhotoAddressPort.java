package com.pawmento.diary.application.port.out;

// 후보 조회에서 찾은 사진 대표 좌표의 주소를 사진의 비공개 후보에 보관한다 (#678-R3)
public interface SaveDiaryPhotoAddressPort {
  void saveAddress(Long assetId, long consentRevision, String placeName);
}
