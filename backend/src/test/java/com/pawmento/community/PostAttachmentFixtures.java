package com.pawmento.community;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;

final class PostAttachmentFixtures {

	private static final String SHA = "a".repeat(64);

	private PostAttachmentFixtures() {
	}

	// 파일 조회를 확인하는 시나리오가 원본과 썸네일의 검증이 끝난 상태에서 시작하게 한다.
	static Image ready(Path storage, SaveMediaAssetPort saveAssets, long memberId, Long petId, String purpose)
			throws IOException {
		String key = UUID.randomUUID().toString();
		Path files = Files.createDirectories(storage.resolve("files"));
		Path original = copyFixture("sample.png", files.resolve(key + ".media"));
		Path thumbnail = copyFixture("sample.jpg", files.resolve(key + ".thumb"));
		long size = Files.size(original);
		Instant now = Instant.now();
		var asset = MediaAsset.create(memberId, petId, purpose, "sample.png", "image/png", size,
			UUID.randomUUID().toString(), now);
		asset.begin(now);
		asset.received(new StoredUpload(size, SHA), now);
		asset.validated(new VerifiedMedia(key, "image/png", size, SHA, null, 1, 1, Files.size(thumbnail)), now);
		asset.temporaryRemoved(now);
		return new Image(saveAssets.save(asset).getId(), original, thumbnail);
	}

	static Path copyFixture(String name, Path path) throws IOException {
		try (var fixture = PostAttachmentFixtures.class.getResourceAsStream("/media/" + name)) {
			Files.copy(fixture, path);
		}
		return path;
	}

	record Image(long id, Path original, Path thumbnail) {
	}
}
