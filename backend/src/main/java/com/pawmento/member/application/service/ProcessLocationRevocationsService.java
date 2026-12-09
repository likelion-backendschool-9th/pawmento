package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.pawmento.member.application.port.in.ProcessLocationRevocationsUseCase;
import com.pawmento.member.application.port.out.EraseRevokedDiaryLocationsPort;
import com.pawmento.member.application.port.out.EraseRevokedPhotoLocationsPort;
import com.pawmento.member.application.port.out.EraseRevokedWalksPort;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;
import com.pawmento.member.application.port.out.LocationRevocationGuard;
import com.pawmento.member.application.port.out.LocationRevocationJob;
import com.pawmento.member.application.port.out.SaveLocationRevocationPort;

import lombok.RequiredArgsConstructor;

// 위치 동의 전체 철회 작업 처리기 (#597 개발 순서 3, #775).
// 작업마다 다이어리 → 사진(수락 때 정한 상한까지) → 산책 → 확인자료 순서로 지운다. 앞 담당이 덜 끝나도 뒤 담당을 계속 불러
// 한 번에 최대한 진행하고, 셋 다 DONE일 때만 COMPLETED로 바꾼다. 아니면 PROCESSING으로 두고 다음 실행에서 처음부터 다시 돈다.
// 각 담당은 다시 불려도 결과가 같아야 한다 (#597-S4). 트랜잭션은 각 담당과 완료 표시가 따로 연다
@Service
@RequiredArgsConstructor
public class ProcessLocationRevocationsService implements ProcessLocationRevocationsUseCase {

	private static final Logger log = LoggerFactory.getLogger(ProcessLocationRevocationsService.class);

	private static final int BATCH_SIZE = 20;

	private final LoadLocationRevocationPort loadLocationRevocationPort;
	private final SaveLocationRevocationPort saveLocationRevocationPort;
	private final EraseRevokedDiaryLocationsPort eraseRevokedDiaryLocationsPort;
	private final EraseRevokedPhotoLocationsPort eraseRevokedPhotoLocationsPort;
	private final EraseRevokedWalksPort eraseRevokedWalksPort;
	private final RevokedLocationUsageEraser revokedLocationUsageEraser;
	private final Clock clock;

	@Override
	public int processPending() {
		int completed = 0;
		long afterId = 0;
		List<LocationRevocationJob> jobs;
		do {
			jobs = loadLocationRevocationPort.findProcessingAfter(afterId, BATCH_SIZE);
			for (LocationRevocationJob job : jobs) {
				afterId = job.id();
				try {
					if (process(job)) {
						completed++;
					}
				}
				catch (RuntimeException e) {
					// 이 작업만 건너뛴다. 동의는 계속 무효이고 다음 실행에서 다시 시도한다 (#597-S4)
					log.error("위치 동의 전체 철회 작업 {}을 처리하지 못했습니다: {}", job.id(), e.getClass().getSimpleName(), e);
				}
			}
		}
		while (jobs.size() == BATCH_SIZE);
		return completed;
	}

	private boolean process(LocationRevocationJob job) {
		Long memberId = job.memberId();
		// 다른 처리기가 이 작업을 먼저 끝내고 회원이 재동의했으면, 이 처리기는 새로 저장한 위치를 지우지 않고 멈춘다 (#597-S5)
		LocationRevocationGuard guard = () -> loadLocationRevocationPort.lockStillProcessing(memberId, job.id());
		LocationErasureProgress diaries = attempt(job, "다이어리",
				() -> eraseRevokedDiaryLocationsPort.eraseWrittenBy(memberId, guard));
		LocationErasureProgress photos = attempt(job, "사진",
				() -> eraseRevokedPhotoLocationsPort.eraseUploadedBy(memberId, job.mediaUpperAssetId(), guard));
		LocationErasureProgress walks = attempt(job, "산책", () -> eraseRevokedWalksPort.eraseWrittenBy(memberId, guard));
		// 수락 때 지웠어도 별도 트랜잭션으로 남는 확인자료가 철회와 겹쳐 늦게 남을 수 있어 매번 다시 지운다 (#510 약관 대조).
		// 다이어리·사진과 같이 작업이 아직 처리 중일 때만 지워, 재동의 뒤 남은 확인자료는 건드리지 않는다 (#597-S5)
		LocationErasureProgress records = attempt(job, "확인자료",
				() -> revokedLocationUsageEraser.eraseIfProcessing(memberId, job.id()) ? LocationErasureProgress.DONE
						: LocationErasureProgress.PENDING);
		if (diaries != LocationErasureProgress.DONE || photos != LocationErasureProgress.DONE
				|| walks != LocationErasureProgress.DONE || records != LocationErasureProgress.DONE) {
			// 연결 전(NOT_READY)에는 작업마다 10분에 한 번씩 남으므로 DEBUG로 둔다 (#846 리뷰)
			log.debug("위치 동의 전체 철회 작업 {}이 아직 끝나지 않았습니다: 다이어리 {}, 사진 {}, 산책 {}, 확인자료 {}", job.id(), diaries,
					photos, walks, records);
			return false;
		}
		saveLocationRevocationPort.complete(job.id(), Instant.now(clock));
		return true;
	}

	// 한 담당이 예외를 던져도 그 담당만 PENDING으로 보고 뒤 담당은 이번 실행에서 계속 부른다 (#597-S4, #846 리뷰)
	private LocationErasureProgress attempt(LocationRevocationJob job, String part,
			Supplier<LocationErasureProgress> erase) {
		try {
			return erase.get();
		}
		catch (RuntimeException e) {
			log.error("위치 동의 전체 철회 작업 {}의 {} 파기가 실패했습니다: {}", job.id(), part, e.getClass().getSimpleName(), e);
			return LocationErasureProgress.PENDING;
		}
	}
}
