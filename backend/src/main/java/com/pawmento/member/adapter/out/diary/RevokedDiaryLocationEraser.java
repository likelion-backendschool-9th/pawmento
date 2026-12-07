package com.pawmento.member.adapter.out.diary;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.diary.application.port.in.DiaryLocationErasurePage;
import com.pawmento.diary.application.port.in.EraseDiaryLocationUseCase;
import com.pawmento.diary.application.port.in.ListDiaryLocationErasureTargetsQuery;
import com.pawmento.diary.application.port.in.ListDiaryLocationErasureTargetsUseCase;
import com.pawmento.member.application.port.out.LocationRevocationGuard;

import lombok.RequiredArgsConstructor;

// diary의 입력 포트로 작성자나 사진 하나를 기준으로 다이어리 위치·장소명·핀을 커서로 끝까지 지운다 (#597-S1·S2, #775).
// 일기 한 건마다 트랜잭션을 따로 연다. 조회 뒤 바뀐 일기(STALE)나 다른 작성자의 독립 위치와 겹친 대상(unresolved)은
// 지우지 않고 남긴 채 끝까지 돈 뒤 false를 돌려준다. 다음 실행에서 처음부터 다시 조회한다.
// 각 트랜잭션은 guard를 먼저 확인한다. 작업이 이미 끝났으면(다른 처리기가 완료한 뒤 재동의) 더 지우지 않고 false다 (#875 리뷰)
@Component
@RequiredArgsConstructor
public class RevokedDiaryLocationEraser {

	private static final int PAGE_SIZE = 100;

	private final ListDiaryLocationErasureTargetsUseCase listDiaryLocationErasureTargetsUseCase;

	private final EraseDiaryLocationUseCase eraseDiaryLocationUseCase;

	private final TransactionTemplate transactionTemplate;

	// authorId와 sourceAssetId 중 하나만 준다. 남김없이 지웠으면 true
	public boolean eraseAll(Long authorId, Long sourceAssetId, LocationRevocationGuard guard) {
		boolean done = true;
		long cursor = 0;
		DiaryLocationErasurePage page;
		do {
			page = listDiaryLocationErasureTargetsUseCase
				.list(new ListDiaryLocationErasureTargetsQuery(authorId, sourceAssetId, cursor, PAGE_SIZE));
			if (!page.unresolved().isEmpty()) {
				done = false;
			}
			for (var target : page.targets()) {
				var result = transactionTemplate.execute(status -> guard.stillProcessing()
						? eraseDiaryLocationUseCase.erase(target) : null);
				if (result == null) {
					return false;
				}
				if (result == EraseDiaryLocationUseCase.Result.STALE) {
					done = false;
				}
			}
			cursor = page.nextCursor();
		}
		while (page.hasMore());
		return done;
	}
}
