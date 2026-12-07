package com.pawmento.member.application.port.out;

// 철회한 회원이 쓴 산책과 좌표를 지운다. 진행 중인 산책도 포함하고 다른 가족의 산책은 남긴다.
// map이 따로 두는 철회용 입력 포트로 연결한다 (#775, 2026-12-06 map 답변)
public interface EraseRevokedWalksPort {

	LocationErasureProgress eraseWrittenBy(Long memberId);
}
