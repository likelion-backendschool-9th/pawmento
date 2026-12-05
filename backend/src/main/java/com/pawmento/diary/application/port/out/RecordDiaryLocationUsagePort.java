package com.pawmento.diary.application.port.out;

// 다이어리 위치를 저장한 사실을 위치정보 확인자료로 남긴다. 좌표는 넘기지 않는다 (#510-S3)
public interface RecordDiaryLocationUsagePort {

  // 위치를 저장한 트랜잭션 안에서 부른다. photo가 true면 사진 촬영 위치, false면 회원이 지도에서 고른 위치다
  void recordDiaryLocation(Long memberId, boolean photo);

  // 사진의 대표 촬영 위치를 주소로 바꾸려고 네이버에 보내기 직전, 조회 트랜잭션 밖에서 부른다. 별도 트랜잭션으로 커밋한다 (#678-S2)
  void recordPhotoAddressLookup(Long memberId);
}
