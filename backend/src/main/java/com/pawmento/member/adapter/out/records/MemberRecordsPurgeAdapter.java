package com.pawmento.member.adapter.out.records;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.in.PurgeMemberPostsUseCase;
import com.pawmento.diary.application.port.in.PurgeDiariesUseCase;
import com.pawmento.map.application.port.in.PurgeWalksUseCase;
import com.pawmento.map.application.port.in.PurgeLocationSearchBudgetsUseCase;
import com.pawmento.member.application.port.out.PurgeMemberRecordsPort;
import com.pawmento.pet.application.port.in.PurgePetUseCase;
import com.pawmento.postcard.application.port.in.PurgePostcardsUseCase;
import com.pawmento.question.application.port.in.PurgeQuestionRecordsUseCase;
import com.pawmento.report.application.port.in.ClearReportSnapshotsUseCase;

import lombok.RequiredArgsConstructor;

// 하드 삭제(#155-R6, #511)가 각 도메인의 정리 입력 포트를 계획 6절 2·3번 순서로 부른다.
// 모든 포트가 Propagation.MANDATORY라 하드 삭제 트랜잭션 안에서만 부를 수 있다
@Component
@RequiredArgsConstructor
class MemberRecordsPurgeAdapter implements PurgeMemberRecordsPort {

	private final PurgeDiariesUseCase diaries;
	private final PurgeQuestionRecordsUseCase questions;
	private final PurgeWalksUseCase walks;
	private final PurgeLocationSearchBudgetsUseCase searchBudgets;
	private final PurgeMemberPostsUseCase posts;
	private final ClearReportSnapshotsUseCase reports;
	private final PurgePostcardsUseCase postcards;
	private final PurgePetUseCase pets;

	// 신고 보관본은 그 회원의 글을 지운 뒤에 비운다
	@Override
	public void deleteWrittenBy(Long memberId) {
		diaries.deleteWrittenBy(memberId);
		questions.deleteWrittenBy(memberId);
		walks.deleteWrittenBy(memberId);
		posts.deleteWrittenBy(memberId);
		reports.clearOfAuthor(memberId);
		postcards.deleteWrittenBy(memberId);
		searchBudgets.deleteWrittenBy(memberId);
	}

	// 반려동물 행은 마지막이다. 다이어리·질문 답변·질문 배정·엽서가 외래 키로 pets를 참조한다.
	// 산책·좌표와 질문 진행은 외래 키가 없어 여기서 빼먹어도 반려동물 삭제가 성공하므로 #155-S20에서 행을 직접 확인한다 (#564 리뷰)
	@Override
	public void deletePet(Long petId) {
		diaries.deleteOfPet(petId);
		questions.deleteOfPet(petId);
		walks.deleteOfPet(petId);
		postcards.deleteOfPet(petId);
		pets.delete(petId);
	}

}
