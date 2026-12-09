package com.pawmento.member.application.port.out;

// 철회한 회원이 쓴 산책과 좌표를 지운다. 진행 중인 산책도 포함하고 다른 가족의 산책은 남긴다.
// map이 따로 두는 철회용 입력 포트로 연결한다 (#775, 2026-12-06 map 답변).
// 다이어리·사진처럼 산책 하나를 지우는 트랜잭션마다 guard를 먼저 확인해, 작업이 끝난 뒤(재동의) 새로 한 산책은 지우지 않는다 (#597-S5)
public interface EraseRevokedWalksPort {

	LocationErasureProgress eraseWrittenBy(Long memberId, LocationRevocationGuard guard);
}
