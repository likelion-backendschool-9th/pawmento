package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.out.CheckPetFamilyPort;
import com.pawmento.member.application.port.out.FeedProfileMediaPort;
import com.pawmento.member.application.port.out.FeedProfilePort;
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
	private final CheckPetFamilyPort checkPetFamilyPort;
	private final HardDeleteMemberPort hardDeleteMemberPort;
	private final FeedProfilePort feedProfilePort;
	private final FeedProfileMediaPort feedProfileMediaPort;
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
		// 아직 소유한 반려동물에 가족이 남아 있으면 아무것도 지우기 전에 건너뛴다. 탈퇴(#383)가 소유권 넘기기(#420)보다
		// 먼저 머지된 사이에 탈퇴한 소유자라면 가족이 남아 있을 수 있고, 지우면 그 가족의 기록까지 사라진다 (#155-S15, #571 리뷰)
		List<Long> petIds = loadOwnedPetIdsPort.ownedPetIds(memberId);
		for (Long petId : petIds) {
			if (checkPetFamilyPort.hasFamily(memberId, petId)) {
				log.error("탈퇴 회원 {}이 소유한 반려동물 {}에 가족이 남아 있어 지우지 않습니다. 소유권을 넘긴 뒤 다시 지웁니다.",
						memberId, petId);
				return false;
			}
		}
		// 2. 그 회원이 남긴 작성물을 반려동물과 상관없이 지운다 (#155-S14)
		purgeMemberRecordsPort.deleteWrittenBy(memberId);
		// 피드 프로필 사진의 참조를 풀고 프로필 줄을 지운다. 회원 행보다 먼저 지워야 외래 키에 걸리지 않는다 (#1096)
		feedProfilePort.load(memberId).ifPresent(profile -> {
			List<Long> photos = profile.photoIds();
			feedProfileMediaPort.lockReferences(memberId, photos, List.of());
			feedProfilePort.delete(memberId);
			feedProfileMediaPort.changeReferences(memberId, photos, List.of());
		});
		// 3. 가족이 없어 넘기지 못한 반려동물을 그 기록과 함께 지운다 (#155-S20)
		for (Long petId : petIds) {
			purgeMemberRecordsPort.deletePet(petId);
		}
		// 4·5. 끊기 대상을 적고 회원에 매인 행과 회원을 지운다
		hardDeleteMemberPort.hardDelete(memberId, now);
		return true;
	}
}
