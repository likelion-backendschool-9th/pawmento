package com.pawmento.media.application.port.out;

// 사진·음성 검증이 쓰는 작업 폴더(GPS가 든 원본 복사본이 생길 수 있음)를 자산 하나 기준으로 지운다 (#597-R5, #875 리뷰).
// 그 자산의 폴더를 모두 지웠고, 어느 자산 것인지 알 수 없는 옛 이름의 폴더도 남아 있지 않을 때만 true다.
// 옛 이름 폴더는 24시간 고아 파일 정리가 지우므로, 그때까지 false로 두어 완료로 넘기지 않는다
public interface DeleteMediaWorkspacesPort {

  boolean deleteFor(Long assetId);
}
