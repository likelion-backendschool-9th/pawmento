package com.pawmento.member.adapter.out.media;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.media.application.port.in.EraseMediaLocationUseCase;
import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase;
import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase.Query;
import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase.Target;
import com.pawmento.member.adapter.out.diary.RevokedDiaryLocationEraser;
import com.pawmento.member.application.port.out.EraseRevokedPhotoLocationsPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;

import lombok.RequiredArgsConstructor;

// 철회한 회원이 올린 다이어리 사진 중 상한 이하를 커서로 돌며 사진마다 지운다 (#597-S1·S2, #775).
// 1) media erase: 후보와 사진 위치 동의를 지운다 2) 그 사진을 근거로 한 다이어리 위치(다른 작성자의 AUTO 포함)를 지운다
// 3) cleanOriginal: 업로드 원본을 지운다. erase가 자산 버전을 올리므로 다시 조회한 최신 대상으로 부른다.
// 한 사진이라도 STALE·수신 중(CLEANUP_PENDING)·남은 다이어리가 있으면 끝까지 돈 뒤 PENDING이다
@Component
@RequiredArgsConstructor
class PhotoLocationErasureAdapter implements EraseRevokedPhotoLocationsPort {

	private static final int PAGE_SIZE = 100;

	private final ListMediaLocationErasureTargetsUseCase listMediaLocationErasureTargetsUseCase;

	private final EraseMediaLocationUseCase eraseMediaLocationUseCase;

	private final RevokedDiaryLocationEraser revokedDiaryLocationEraser;

	private final TransactionTemplate transactionTemplate;

	@Override
	public LocationErasureProgress eraseUploadedBy(Long memberId, long upperAssetId) {
		boolean done = true;
		long after = 0;
		ListMediaLocationErasureTargetsUseCase.Page page;
		do {
			page = listMediaLocationErasureTargetsUseCase.list(new Query(memberId, after, upperAssetId, PAGE_SIZE));
			for (Target target : page.targets()) {
				if (!erase(target)) {
					done = false;
				}
			}
			after = page.nextAfterAssetId();
		}
		while (page.hasMore());
		return done ? LocationErasureProgress.DONE : LocationErasureProgress.PENDING;
	}

	private boolean erase(Target target) {
		var erased = transactionTemplate.execute(status -> eraseMediaLocationUseCase.erase(target));
		if (erased == EraseMediaLocationUseCase.Result.STALE) {
			return false;
		}
		boolean diaries = revokedDiaryLocationEraser.eraseAll(null, target.assetId());
		if (erased == EraseMediaLocationUseCase.Result.ABSENT) {
			return diaries;
		}
		Target latest = latest(target);
		if (latest == null) {
			return diaries;
		}
		var cleaned = transactionTemplate.execute(status -> eraseMediaLocationUseCase.cleanOriginal(latest));
		return diaries && (cleaned == EraseMediaLocationUseCase.Result.CLEANED
				|| cleaned == EraseMediaLocationUseCase.Result.ABSENT);
	}

	// erase 커밋 뒤 같은 사진 하나만 다시 조회한다. 그사이 지워졌으면 null
	private Target latest(Target target) {
		var page = listMediaLocationErasureTargetsUseCase
			.list(new Query(target.uploaderMemberId(), target.assetId() - 1, target.assetId(), 1));
		return page.targets().isEmpty() ? null : page.targets().getFirst();
	}
}
