package com.pawmento.map.application.port.in;

import java.util.List;

// 위치 동의 전체 철회 작업(#597, #775)이 부른다. 철회한 회원이 시작한 산책을 반려동물·진행 상태와 상관없이 좌표·일시정지 구간·사진과
// 함께 지우고, 다른 가족이 한 산책은 남긴다. 하드 삭제용 PurgeWalksUseCase와 달리 산책 하나씩 지운다. 부르는 쪽이 산책마다
// 트랜잭션을 열고 그 안에서 철회 작업이 아직 처리 중인지 먼저 확인해, 재동의 뒤 새로 한 산책을 지우지 않게 하려는 것이다 (#597-S5)
public interface EraseRevokedWalksUseCase {

	// 회원이 시작한 산책 id를 afterId보다 큰 것부터 id 순으로 limit개까지 돌려준다
	List<Long> findWrittenBy(Long memberId, long afterId, int limit);

	// 산책 행을 잠그고 지운다. 이미 지웠거나 그 회원이 시작한 산책이 아니면 아무것도 하지 않아 다시 불러도 결과가 같다.
	// 권한을 확인하지 않으므로 철회 작업의 트랜잭션 안에서만 부를 수 있다
	void erase(Long memberId, Long walkId);
}
