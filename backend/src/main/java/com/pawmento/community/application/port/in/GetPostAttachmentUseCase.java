package com.pawmento.community.application.port.in;

import java.io.InputStream;
import java.util.function.Supplier;

public interface GetPostAttachmentUseCase {

	File get(Long postId, Long assetId, boolean thumbnail);

	record File(String filename, String mimeType, long sizeBytes, Supplier<InputStream> content) {
	}
}
