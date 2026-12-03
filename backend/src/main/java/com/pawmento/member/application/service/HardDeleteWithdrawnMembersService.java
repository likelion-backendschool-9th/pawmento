package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.out.HardDeleteMemberPort;
import com.pawmento.member.application.port.out.LoadExpiredWithdrawalsPort;
import com.pawmento.member.application.port.out.LoadOwnedPetIdsPort;
import com.pawmento.member.application.port.out.LockMemberForHardDeletePort;
import com.pawmento.member.application.port.out.PurgeMemberRecordsPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 마감이 지난 탈퇴 회원을 한 명씩 각자의 트랜잭션으로 지운다. 한 명이 실패해도 다른 회원은 계속 지운다 (#155-R6)
@Service
@RequiredArgsConstructor
public class HardDeleteWithdrawnMembersService implements HardDeleteWithdrawnMembersUseCase {

	private static final Logger log = LoggerFactory.getLogger(HardDeleteWithdrawnMembersService.class);

	private final LoadExpiredWithdrawalsPort loadExpiredWithdrawalsPort;
	private final LockMemberForHardDeletePort lockMemberForHardDeletePort;
	private final PurgeMemberRecordsPort purgeMemberRecordsPort;
	private final LoadOwnedPetIdsPort loadOwnedPetIdsPort;
	private final HardDeleteMemberPort hardDeleteMemberPort;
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

	// 계획 6절의 한 회원 삭제 순서(1~5)를 한 트랜잭션에서 한다. 하나라도 실패하면 그 회원의 삭제 전체가 롤백된다
	private boolean deleteOne(Long memberId, Instant now) {
		// 1. 잠근 뒤 다시 확인한다. 그 사이 복구했거나 아직 마감 전이면 건너뛴다 (#155-S15, #155-S18)
		Member member = lockMemberForHardDeletePort.lockForHardDelete(memberId).orElse(null);
		if (member == null || !member.isWithdrawn() || member.isRestorableAt(now)) {
			return false;
		}
		// 2. 그 회원이 남긴 작성물을 반려동물과 상관없이 지운다 (#155-S14)
		purgeMemberRecordsPort.deleteWrittenBy(memberId);
		// 3. 가족이 없어 넘기지 못한 반려동물을 그 기록과 함께 지운다 (#155-S20).
		// 2의 정리가 영속성 컨텍스트를 비울 수 있어 목록은 그 뒤에 읽는다
		for (Long petId : loadOwnedPetIdsPort.ownedPetIds(memberId)) {
			purgeMemberRecordsPort.deletePet(petId);
		}
		// 4·5. 끊기 대상을 적고 회원에 매인 행과 회원을 지운다
		hardDeleteMemberPort.hardDelete(memberId, now);
		return true;
	}
}
