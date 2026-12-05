package com.pawmento.diary.application.port.out;

import java.util.Collection;

// 다이어리 위치를 저장한 사실을 위치정보 확인자료로 남긴다. 좌표는 넘기지 않는다 (#510-S3)
public interface RecordDiaryLocationUsagePort {

  // 위치를 저장한 트랜잭션 안에서 부른다. photo가 true면 사진 촬영 위치, false면 회원이 지도에서 고른 위치다
  void recordDiaryLocation(Long memberId, boolean photo);

  // 위치를 장소 이름으로 바꾸려고 네이버에 보내기 직전, 트랜잭션 밖에서 부른다. 별도 트랜잭션으로 커밋한다.
  // 후보 조회(#678-S2)와 저장 때 이름이 없는 위치(#510-S4)가 함께 쓴다. photo가 true면 사진 촬영 위치, false면 고른 위치다
  void recordAddressLookup(Long memberId, boolean photo);

  // 가족에게 보여 준 다이어리 위치의 주인과 출처. 좌표는 담지 않는다. photo가 true면 사진 촬영 위치, false면 고른 위치다
  record ViewedLocation(Long ownerId, boolean photo) {}

  // 다른 가족의 다이어리 위치를 보여 준 사실. 조회 트랜잭션이 끝난 뒤 응답 전에 부르고, 별도 트랜잭션으로 커밋한다 (#510-S6)
  void recordFamilyView(Long viewerId, Collection<ViewedLocation> locations);
}
