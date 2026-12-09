package com.pawmento.member.application.port.in;

public interface GetFeedProfileUseCase {

	// 저장한 적이 없으면 빈 소개와 사진 없음이다
	FeedProfileResult get(Long memberId);
}
