package com.pawmento.community.application.port.out;

import java.util.List;

import com.pawmento.community.application.port.in.GetPostAttachmentUseCase.File;

public interface PostMediaPort {

	void changeReferences(Long memberId, List<Long> previous, List<Long> requested);

	void lockReferences(Long memberId, List<Long> previous, List<Long> requested);

	File getFile(Long assetId, boolean thumbnail);
}
