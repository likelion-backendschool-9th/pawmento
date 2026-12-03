package com.pawmento.community.application.port.out;

import java.util.Optional;

import com.pawmento.community.application.port.in.PostForReportResult;

public interface LoadPostForReportPort {

	Optional<PostForReportResult> findForReport(Long postId);
}
