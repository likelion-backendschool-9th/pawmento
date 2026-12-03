package com.pawmento.community.application.port.out;

import java.util.List;
import java.util.Optional;

import com.pawmento.community.application.port.in.PostForReportResult;

public interface LoadPostForReportPort {

	Optional<List<Long>> findAttachmentIdsForReport(Long postId);

	Optional<PostForReportResult> findForReport(Long postId);
}
