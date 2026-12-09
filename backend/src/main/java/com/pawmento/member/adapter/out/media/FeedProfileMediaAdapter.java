package com.pawmento.member.adapter.out.media;

import java.util.List;

import org.springframework.stereotype.Component;

import com.pawmento.global.exception.StateConflictException;
import com.pawmento.media.application.port.in.ChangeMediaReferencesCommand;
import com.pawmento.media.application.port.in.ChangeMediaReferencesUseCase;
import com.pawmento.media.application.port.in.GetAttachedMediaQuery;
import com.pawmento.media.application.port.in.GetAttachedMediaUseCase;
import com.pawmento.media.application.port.in.LockMediaReferencesCommand;
import com.pawmento.media.application.port.in.LockMediaReferencesUseCase;
import com.pawmento.member.application.exception.FeedProfilePhotoNotFoundException;
import com.pawmento.member.application.port.out.FeedProfileMediaPort;
import com.pawmento.member.application.port.in.GetFeedProfilePhotoUseCase.Photo;

import lombok.RequiredArgsConstructor;

// 반려동물 없이 회원이 올린 프로필 사진이라 petId는 null이다 (#1096)
@Component
@RequiredArgsConstructor
class FeedProfileMediaAdapter implements FeedProfileMediaPort {

	private static final String PURPOSE = "MEMBER_PROFILE";

	private final ChangeMediaReferencesUseCase references;

	private final GetAttachedMediaUseCase files;

	private final LockMediaReferencesUseCase locks;

	@Override
	public void lockReferences(Long memberId, List<Long> previous, List<Long> requested) {
		locks.lock(new LockMediaReferencesCommand(memberId, null, previous, requested, PURPOSE));
	}

	@Override
	public void changeReferences(Long memberId, List<Long> previous, List<Long> requested) {
		references.change(new ChangeMediaReferencesCommand(memberId, null, previous, requested, PURPOSE));
	}

	// 커뮤니티 글 사진(PostMediaAdapter.getFile)과 같다
	@Override
	public Photo getFile(Long assetId, boolean thumbnail) {
		try {
			var file = files.get(new GetAttachedMediaQuery(null, assetId, thumbnail, PURPOSE));
			return new Photo(file.filename(), file.mimeType(), file.sizeBytes(), file.content());
		} catch (StateConflictException e) {
			throw new FeedProfilePhotoNotFoundException();
		}
	}
}
