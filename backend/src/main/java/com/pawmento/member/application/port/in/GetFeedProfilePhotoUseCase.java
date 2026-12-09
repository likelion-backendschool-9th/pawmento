package com.pawmento.member.application.port.in;

import java.io.InputStream;
import java.util.function.Supplier;

public interface GetFeedProfilePhotoUseCase {

	Photo get(GetFeedProfilePhotoQuery query);

	record Photo(String filename, String mimeType, long sizeBytes, Supplier<InputStream> content) {
	}
}
