package com.pawmento.member.application.port.out;

import java.util.List;

// 연결 끊기 대기열(social_unlink_retry). 제공자 호출은 트랜잭션 밖에서 하므로 메서드마다 따로 커밋한다 (#155-S16)
public interface SocialUnlinkQueuePort {

	// 먼저 올라온 순서
	List<PendingUnlink> loadPending();

	// 끊었거나, 이미 끊겼거나, 끊을 수 없거나, 같은 계정으로 다시 가입했거나, 3번 실패했을 때
	void remove(Long id);

	// 실패 1회를 기록한다. 다음 작업에서 다시 시도한다
	void recordFailure(Long id);
}
