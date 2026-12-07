package com.pawmento.member.adapter.out.media;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.media.application.port.in.EraseMediaLocationUseCase;
import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase;
import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase.Query;
import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase.Target;
import com.pawmento.member.adapter.out.diary.RevokedDiaryLocationEraser;
import com.pawmento.member.application.port.out.EraseRevokedPhotoLocationsPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;
import com.pawmento.member.application.port.out.LocationRevocationGuard;

import lombok.RequiredArgsConstructor;

// 철회한 회원이 올린 다이어리 사진 중 상한 이하를 커서로 돌며 사진마다 지운다 (#597-S1·S2, #775).
// 1) media erase: 후보와 사진 위치 동의를 지운다 2) 그 사진을 근거로 한 다이어리 위치(다른 작성자의 AUTO 포함)를 지운다
// 3) cleanOriginal: 업로드 원본과 그 사진의 검증 작업 폴더를 지운다. erase가 자산 버전을 올리므로 다시 조회한 최신 대상으로 부른다.
// 한 사진이라도 STALE·수신 중이거나 작업 폴더가 남았거나(CLEANUP_PENDING)·남은 다이어리가 있으면 끝까지 돈 뒤 PENDING이다.
// 한 사진의 정리가 예외로 끝나도(파일 잠금 등) 그 사진만 미완료로 두고 다음 사진을 계속 처리한다 (#875 리뷰).
// 각 트랜잭션은 guard를 먼저 확인하고, 작업이 이미 끝났으면 더 지우지 않는다 (#875 리뷰)
@Component
@RequiredArgsConstructor
class PhotoLocationErasureAdapter implements EraseRevokedPhotoLocationsPort {

	private static final Logger log = LoggerFactory.getLogger(PhotoLocationErasureAdapter.class);

	private static final int PAGE_SIZE = 100;

	private final ListMediaLocationErasureTargetsUseCase listMediaLocationErasureTargetsUseCase;

	private final EraseMediaLocationUseCase eraseMediaLocationUseCase;

	private final RevokedDiaryLocationEraser revokedDiaryLocationEraser;

	private final TransactionTemplate transactionTemplate;

	@Override
	public LocationErasureProgress eraseUploadedBy(Long memberId, long upperAssetId, LocationRevocationGuard guard) {
		boolean done = true;
		long after = 0;
		ListMediaLocationErasureTargetsUseCase.Page page;
		do {
			page = listMediaLocationErasureTargetsUseCase.list(new Query(memberId, after, upperAssetId, PAGE_SIZE));
			for (Target target : page.targets()) {
				Step step = eraseSafely(target, guard);
				if (step == Step.STOPPED) {
					return LocationErasureProgress.PENDING;
				}
				if (step == Step.PENDING) {
					done = false;
				}
			}
			after = page.nextAfterAssetId();
		}
		while (page.hasMore());
		return done ? LocationErasureProgress.DONE : LocationErasureProgress.PENDING;
	}

	private enum Step { DONE, PENDING, STOPPED }

	// 정리 실패는 이 사진만 미완료로 두고 원인 종류만 남긴다. 다음 실행에서 처음부터 다시 확인한다
	private Step eraseSafely(Target target, LocationRevocationGuard guard) {
		try {
			return erase(target, guard);
		}
		catch (RuntimeException e) {
			log.warn("철회한 사진 {}의 위치를 정리하지 못했습니다: {}", target.assetId(), e.getClass().getSimpleName());
			return Step.PENDING;
		}
	}

	private Step erase(Target target, LocationRevocationGuard guard) {
		var erased = transactionTemplate.execute(status -> guard.stillProcessing()
				? eraseMediaLocationUseCase.erase(target) : null);
		if (erased == null) {
			return Step.STOPPED;
		}
		if (erased == EraseMediaLocationUseCase.Result.STALE) {
			return Step.PENDING;
		}
		// 다이어리가 남아도 원본 정리는 계속한다. 원본은 이 사진만의 것이라 다이어리와 상관없이 지워도 된다
		boolean diaries = revokedDiaryLocationEraser.eraseAll(null, target.assetId(), guard);
		if (erased == EraseMediaLocationUseCase.Result.ABSENT) {
			return diaries ? Step.DONE : Step.PENDING;
		}
		Target latest = latest(target);
		if (latest == null) {
			return diaries ? Step.DONE : Step.PENDING;
		}
		var cleaned = transactionTemplate.execute(status -> guard.stillProcessing()
				? eraseMediaLocationUseCase.cleanOriginal(latest) : null);
		if (cleaned == null) {
			return Step.STOPPED;
		}
		return diaries && (cleaned == EraseMediaLocationUseCase.Result.CLEANED
				|| cleaned == EraseMediaLocationUseCase.Result.ABSENT) ? Step.DONE : Step.PENDING;
	}

	// erase 커밋 뒤 같은 사진 하나만 다시 조회한다. 그사이 지워졌으면 null
	private Target latest(Target target) {
		var page = listMediaLocationErasureTargetsUseCase
			.list(new Query(target.uploaderMemberId(), target.assetId() - 1, target.assetId(), 1));
		return page.targets().isEmpty() ? null : page.targets().getFirst();
	}
}
