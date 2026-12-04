package com.pawmento.support;

import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PetRegistrationPhotos {

	private final SaveMediaAssetPort save;
	private final Clock clock;
	private final JwtDecoder jwt;

	// 등록·조회 시나리오가 사진의 검증 완료 상태부터 시작하도록 준비한다.
	// 실제 파일 수신·검증·조회는 MediaUploadScenarioTest가 확인한다.
	public long ready(long memberId) {
		var now = clock.instant();
		String key = UUID.randomUUID().toString();
		String hash = "a".repeat(64);
		var asset = MediaAsset.create(memberId, null, "PET_PROFILE", "fixture.png", "image/png", 3, key, now);
		asset.begin(now);
		asset.received(new StoredUpload(3, hash), now);
		asset.validated(new VerifiedMedia(key, "image/png", 3, hash, null, 1, 1, null), now);
		return save.save(asset).getId();
	}

	public String addTo(String body, Cookie cookie) {
		return addTo(body, Long.parseLong(jwt.decode(cookie.getValue()).getSubject()));
	}

	public String addTo(String body, long memberId) {
		String json = body.stripTrailing();
		return json.substring(0, json.length() - 1) + ",\"profilePhotoAssetId\":" + ready(memberId) + "}";
	}
}
