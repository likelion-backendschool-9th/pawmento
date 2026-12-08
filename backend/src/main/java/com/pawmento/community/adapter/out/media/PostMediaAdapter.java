package com.pawmento.community.adapter.out.media;

import java.util.List;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.exception.PostAttachmentNotFoundException;
import com.pawmento.community.application.port.in.GetPostAttachmentUseCase.File;
import com.pawmento.community.application.port.out.PostMediaPort;
import com.pawmento.global.exception.StateConflictException;
import com.pawmento.media.application.port.in.ChangeMediaReferencesCommand;
import com.pawmento.media.application.port.in.ChangeMediaReferencesUseCase;
import com.pawmento.media.application.port.in.GetAttachedMediaQuery;
import com.pawmento.media.application.port.in.GetAttachedMediaUseCase;
import com.pawmento.media.application.port.in.LockMediaReferencesCommand;
import com.pawmento.media.application.port.in.LockMediaReferencesUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PostMediaAdapter implements PostMediaPort {

	private static final String PURPOSE = "COMMUNITY_POST_ATTACHMENT";

	private final ChangeMediaReferencesUseCase references;
	private final LockMediaReferencesUseCase locks;
	private final GetAttachedMediaUseCase files;

	@Override
	public void changeReferences(Long memberId, List<Long> previous, List<Long> requested) {
		references.change(new ChangeMediaReferencesCommand(memberId, null, previous, requested, PURPOSE));
	}

	@Override
	public void lockReferences(Long memberId, List<Long> previous, List<Long> requested) {
		locks.lock(new LockMediaReferencesCommand(memberId, null, previous, requested, PURPOSE));
	}

	@Override
	public File getFile(Long assetId, boolean thumbnail) {
		try {
			var file = files.get(new GetAttachedMediaQuery(null, assetId, thumbnail, PURPOSE));
			return new File(file.filename(), file.mimeType(), file.sizeBytes(), file.content());
		}
		catch (StateConflictException e) {
			throw new PostAttachmentNotFoundException();
		}
	}
}
