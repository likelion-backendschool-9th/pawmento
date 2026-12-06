package com.pawmento.community.application.port.in;

import java.io.InputStream;
import java.util.function.Supplier;

public interface GetPostAttachmentUseCase {

	File get(GetPostAttachmentQuery query);

	record File(String filename, String mimeType, long sizeBytes, Supplier<InputStream> content) {
	}
}
