package com.pawmento.member.application.port.out;

// 철회 작업에서 한 담당(다이어리·사진·산책)이 지운 결과 (#775).
// DONE만 그 담당이 끝났다는 뜻이다. PENDING(남은 대상·다시 확인할 대상이 있음)과 NOT_READY(아직 연결 안 됨)는
// 작업을 완료로 바꾸지 않고 다음 실행에서 다시 부른다
public enum LocationErasureProgress {
	DONE, PENDING, NOT_READY
}
