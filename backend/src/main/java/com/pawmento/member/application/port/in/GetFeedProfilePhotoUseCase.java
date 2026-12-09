package com.pawmento.member.application.port.in;

import java.io.InputStream;
import java.util.Collection;
import java.util.Map;
import java.util.function.Supplier;

public interface GetFeedProfilePhotoUseCase {

	Photo get(GetFeedProfilePhotoQuery query);

	// 탈퇴 대기가 아니고 프로필 사진이 있는 회원의 주소만 돌려준다.
	Map<Long, String> listAvatarUrls(Collection<Long> memberIds);

	record Photo(String filename, String mimeType, long sizeBytes, Supplier<InputStream> content) {
	}
}
