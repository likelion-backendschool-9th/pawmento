package com.pawmento.member.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.UpdateFeedProfileCommand;
import com.pawmento.member.application.port.in.UpdateFeedProfileUseCase;
import com.pawmento.member.application.port.out.FeedProfileMediaPort;
import com.pawmento.member.application.port.out.FeedProfilePort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.FeedProfile;

import lombok.RequiredArgsConstructor;

// 피드 프로필의 소개와 사진을 저장한다 (#1096)
@Service
@RequiredArgsConstructor
public class UpdateFeedProfileService implements UpdateFeedProfileUseCase {

	private final LoadMemberPort loadMemberPort;

	private final FeedProfilePort profiles;

	private final FeedProfileMediaPort media;

	@Override
	@Transactional
	public void update(UpdateFeedProfileCommand command) {
		// 같은 회원의 프로필 저장끼리 줄을 세운다. 앞의 저장이 바꾼 사진을 뒤의 저장이 예전 사진으로 읽어야 참조 수가 맞는다.
		// 닉네임 변경과 같은 회원 행 잠금을 쓴다
		loadMemberPort.loadForNicknameChange(command.memberId())
				.filter(member -> !member.isWithdrawn())
				.orElseThrow(MemberNotFoundException::new);
		FeedProfile next = FeedProfile.of(command.memberId(), command.bio(), command.avatarAssetId(),
				command.coverAssetId());
		FeedProfile current = profiles.load(command.memberId()).orElse(FeedProfile.empty(command.memberId()));
		List<Long> previous = current.photoIds();
		List<Long> requested = next.photoIds();
		boolean photosChanged = !previous.equals(requested);
		// 커뮤니티 글 사진과 같은 순서다: 사진 잠금 → 저장 → 참조 수 옮기기 (PostAttachmentService.replace)
		if (photosChanged) {
			media.lockReferences(command.memberId(), previous, requested);
		}
		profiles.save(next);
		if (photosChanged) {
			media.changeReferences(command.memberId(), previous, requested);
		}
	}
}
