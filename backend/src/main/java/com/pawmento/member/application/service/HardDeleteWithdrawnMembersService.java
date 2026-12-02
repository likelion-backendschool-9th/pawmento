package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.out.CheckOwnedPetsPort;
import com.pawmento.member.application.port.out.HardDeleteMemberPort;
import com.pawmento.member.application.port.out.LoadExpiredWithdrawalsPort;
import com.pawmento.member.application.port.out.LockMemberForHardDeletePort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 마감이 지난 탈퇴 회원을 한 명씩 각자의 트랜잭션으로 지운다. 한 명이 실패해도 다른 회원은 계속 지운다 (#155-R6)
@Service
@RequiredArgsConstructor
public class HardDeleteWithdrawnMembersService implements HardDeleteWithdrawnMembersUseCase {

	private static final Logger log = LoggerFactory.getLogger(HardDeleteWithdrawnMembersService.class);

	private final LoadExpiredWithdrawalsPort loadExpiredWithdrawalsPort;
	private final LockMemberForHardDeletePort lockMemberForHardDeletePort;
	private final HardDeleteMemberPort hardDeleteMemberPort;
	private final CheckOwnedPetsPort checkOwnedPetsPort;
	private final TransactionTemplate transaction;
	private final Clock clock;

	@Override
	public int deleteExpired() {
		Instant now = Instant.now(clock);
		List<Long> candidates = loadExpiredWithdrawalsPort.loadWithdrawnBefore(now.minus(Member.RETENTION));
		int deleted = 0;
		for (Long memberId : candidates) {
			try {
				if (Boolean.TRUE.equals(transaction.execute(status -> deleteOne(memberId, now)))) {
					deleted++;
				}
			}
			catch (RuntimeException e) {
				// 이 회원의 삭제만 롤백된다. 다음 작업에서 다시 시도한다
				log.error("탈퇴 회원 {}을 지우지 못했습니다: {}", memberId, e.getClass().getSimpleName(), e);
			}
		}
		return deleted;
	}

	private boolean deleteOne(Long memberId, Instant now) {
		// 잠근 뒤 다시 확인한다. 그 사이 복구했거나 아직 마감 전이면 건너뛴다 (#155-S15, #155-S18)
		Member member = lockMemberForHardDeletePort.lockForHardDelete(memberId).orElse(null);
		if (member == null || !member.isWithdrawn() || member.isRestorableAt(now)) {
			return false;
		}
		// 가족이 없어 넘기지 못한 반려동물과 그 기록 정리는 다음 단계(#155-S20)다. 그 전까지는 지우지 않고 남긴다
		if (checkOwnedPetsPort.ownsPets(memberId)) {
			log.info("탈퇴 회원 {}이 아직 반려동물을 소유해 이번 작업에서 지우지 않습니다.", memberId);
			return false;
		}
		hardDeleteMemberPort.hardDelete(memberId, now);
		return true;
	}
}
