package com.pawmento.member.application.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.pawmento.member.application.port.in.UnlinkSocialAccountsUseCase;
import com.pawmento.member.application.port.out.EncryptSocialTokenPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.PendingUnlink;
import com.pawmento.member.application.port.out.SocialUnlinkQueuePort;
import com.pawmento.member.application.port.out.UnlinkSocialAccountPort;
import com.pawmento.member.application.port.out.UnlinkSocialAccountPort.UnlinkResult;

import lombok.RequiredArgsConstructor;

// 하드 삭제를 커밋한 뒤 대기열의 계정마다 제공자 연결을 끊는다. 제공자 호출을 트랜잭션 안에서 하지 않으려고 @Transactional을 두지 않는다 (#155-S14)
// 실패하면 다음 작업에서 다시 하고, 3번째 실패에서 포기한다 (#155-S16). 이미 끊겼으면 성공이다 (#155-S17)
@Service
@RequiredArgsConstructor
public class UnlinkSocialAccountsService implements UnlinkSocialAccountsUseCase {

	private static final Logger log = LoggerFactory.getLogger(UnlinkSocialAccountsService.class);

	static final int MAX_ATTEMPTS = 3;

	private final SocialUnlinkQueuePort queuePort;
	private final LoadMemberPort loadMemberPort;
	private final EncryptSocialTokenPort encryptSocialTokenPort;
	private final UnlinkSocialAccountPort unlinkSocialAccountPort;

	@Override
	public int unlinkPending() {
		int unlinked = 0;
		for (PendingUnlink pending : queuePort.loadPending()) {
			try {
				if (unlinkOne(pending)) {
					unlinked++;
				}
			}
			catch (RuntimeException e) {
				// 이 행만 건너뛴다. 행이 남아 있으니 다음 작업에서 다시 시도한다
				log.error("소셜 연결 끊기 대기 {}를 처리하지 못했습니다: {}", pending.id(), e.getClass().getSimpleName(), e);
			}
		}
		return unlinked;
	}

	private boolean unlinkOne(PendingUnlink pending) {
		// 같은 제공자 계정으로 새 회원이 가입했으면 그 회원의 연결이라 끊지 않는다 (#155-S16)
		if (loadMemberPort.loadByProvider(pending.provider(), pending.providerUserId()).isPresent()) {
			queuePort.remove(pending.id());
			return false;
		}
		String refreshToken = pending.encryptedToken() == null ? null
				: encryptSocialTokenPort.decrypt(pending.encryptedToken()).orElse(null);
		UnlinkResult result = unlinkSocialAccountPort.unlink(pending.provider(), pending.providerUserId(), refreshToken);
		if (result == UnlinkResult.FAILED) {
			recordFailure(pending);
			return false;
		}
		// 끊었거나, 이미 끊겼거나, 키·토큰이 없어 끊을 수 없다. 다시 해도 달라지지 않는다
		queuePort.remove(pending.id());
		return result == UnlinkResult.UNLINKED;
	}

	private void recordFailure(PendingUnlink pending) {
		int failures = pending.attempts() + 1;
		if (failures >= MAX_ATTEMPTS) {
			log.error("{} 계정의 연결 끊기가 {}번 실패해 포기합니다. 대기 {}", pending.provider(), failures, pending.id());
			queuePort.remove(pending.id());
			return;
		}
		queuePort.recordFailure(pending.id());
	}
}
