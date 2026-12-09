package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/mypage/feed.md의 피드 프로필 저장(#1096)에 있다.
// 사진은 커뮤니티 글 사진 시나리오(PostAttachmentScenarioTest)처럼 검증을 마친 READY 자산으로 시작한다.
// 업로드·검사 자체는 media 시나리오가 확인하고, 여기서는 프로필이 어떤 사진을 가리키고 참조 수가 맞는지만 본다
@PawmentoSpringTest
@AutoConfigureMockMvc
class FeedProfileScenarioTest {

	private static final String SHA = "a".repeat(64);
	private static final String PURPOSE = "MEMBER_PROFILE";

	@TempDir
	static Path storage;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("pawmento.media.root", storage::toString);
	}

	@Autowired MockMvc mvc;
	@Autowired SignUpTokens signUpTokens;
	@Autowired SaveMediaAssetPort saveAssets;
	@Autowired HardDeleteWithdrawnMembersUseCase hardDelete;
	@Autowired JdbcTemplate jdbc;

	@Test
	@DisplayName("#1096-S1 소개·프로필 사진·커버 사진을 저장하면 다른 회원이 피드 프로필로 받고 사진을 보며, 사진마다 참조가 하나다. 로그인하지 않으면 사진은 401이다")
	void saveAndShowFeedProfile() throws Exception {
		Account owner = login();
		Account viewer = login();
		Image avatar = ready(owner.id(), PURPOSE);
		Image cover = ready(owner.id(), PURPOSE);

		save(owner, "  느린 산책을 좋아해요  ", avatar.id(), cover.id()).andExpect(status().isNoContent());

		String avatarUrl = "/api/v1/members/" + owner.id() + "/profile-photos/avatar?v=" + avatar.id();
		String coverUrl = "/api/v1/members/" + owner.id() + "/profile-photos/cover?v=" + cover.id();
		profile(viewer, owner)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.bio").value("느린 산책을 좋아해요"))
			.andExpect(jsonPath("$.avatarUrl").value(avatarUrl))
			.andExpect(jsonPath("$.coverUrl").value(coverUrl));
		mvc.perform(get(avatarUrl).cookie(viewer.cookie()))
			.andExpect(status().isOk())
			.andExpect(content().contentType("image/png"))
			.andExpect(content().bytes(Files.readAllBytes(avatar.original())))
			.andExpect(header().string("Cache-Control", "private, no-store"))
			.andExpect(header().string("X-Content-Type-Options", "nosniff"));
		mvc.perform(get("/api/v1/members/" + owner.id() + "/profile-photos/cover/thumbnail").cookie(viewer.cookie()))
			.andExpect(status().isOk())
			.andExpect(content().contentType("image/jpeg"))
			.andExpect(content().bytes(Files.readAllBytes(cover.thumbnail())));
		assertThat(references(avatar.id())).isOne();
		assertThat(references(cover.id())).isOne();

		mvc.perform(get(avatarUrl)).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("#1096-S2 사진을 바꾸거나 지우면 예전 사진의 참조가 풀리고, 남이 올린 사진은 403, 다른 용도 사진은 409, 긴 소개와 같은 사진 두 자리는 400이고 소개는 공백을 지운 글자 수로 세며 실패한 저장은 아무것도 바꾸지 않는다. 탈퇴 대기 회원의 사진은 404다")
	void changeAndRejectFeedProfile() throws Exception {
		Account owner = login();
		Account other = login();
		Image avatar = ready(owner.id(), PURPOSE);
		Image next = ready(owner.id(), PURPOSE);
		Image cover = ready(owner.id(), PURPOSE);
		Image othersPhoto = ready(other.id(), PURPOSE);
		Image postPhoto = ready(owner.id(), "COMMUNITY_POST_ATTACHMENT");
		save(owner, "처음 소개", avatar.id(), cover.id()).andExpect(status().isNoContent());

		// 프로필 사진은 바꾸고 커버 사진은 지운다
		save(owner, "", next.id(), null).andExpect(status().isNoContent());

		assertThat(references(avatar.id())).isZero();
		assertThat(references(cover.id())).isZero();
		assertThat(references(next.id())).isOne();
		profile(other, owner)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.bio").value(""))
			.andExpect(jsonPath("$.avatarUrl").value(
					"/api/v1/members/" + owner.id() + "/profile-photos/avatar?v=" + next.id()))
			.andExpect(jsonPath("$.coverUrl").value(nullValue()));
		mvc.perform(get("/api/v1/members/" + owner.id() + "/profile-photos/cover").cookie(other.cookie()))
			.andExpect(status().isNotFound());

		save(owner, "", othersPhoto.id(), null).andExpect(status().isForbidden());
		save(owner, "", postPhoto.id(), null).andExpect(status().isConflict());
		save(owner, "가".repeat(161), next.id(), null).andExpect(status().isBadRequest());
		// 소개는 앞뒤 공백을 지운 뒤 글자로 센다. 이모지 160자와 끝 공백이 붙은 160자는 저장된다 (#1096 리뷰)
		save(owner, "🐶".repeat(160), next.id(), null).andExpect(status().isNoContent());
		save(owner, "가".repeat(160) + "  ", next.id(), null).andExpect(status().isNoContent());
		save(owner, "", next.id(), next.id()).andExpect(status().isBadRequest());
		assertThat(references(next.id())).isOne();
		assertThat(references(othersPhoto.id())).isZero();
		assertThat(references(postPhoto.id())).isZero();
		var savedProfile = profile(other, owner)
			.andExpect(jsonPath("$.avatarUrl").value(
					"/api/v1/members/" + owner.id() + "/profile-photos/avatar?v=" + next.id()))
			.andReturn();
		String avatarUrl = JsonPath.read(savedProfile.getResponse().getContentAsString(), "$.avatarUrl");

		// #1091-S10 탈퇴 전에 받은 주소는 탈퇴 대기 중에는 막히고 복구하면 다시 열린다.
		jdbc.update("update member set status = 'WITHDRAWN', withdrawn_at = now() where id = ?", owner.id());
		mvc.perform(get(avatarUrl).cookie(other.cookie()))
			.andExpect(status().isNotFound());

		jdbc.update("update member set status = 'ACTIVE', withdrawn_at = null where id = ?", owner.id());
		mvc.perform(get(avatarUrl).cookie(other.cookie()))
			.andExpect(status().isOk())
			.andExpect(content().bytes(Files.readAllBytes(next.original())));
	}

	@Test
	@DisplayName("#1096-S3 탈퇴 30일이 지나 회원을 지우면 피드 프로필도 지우고 사진 참조를 푼다")
	void hardDeleteRemovesFeedProfile() throws Exception {
		Account owner = login();
		Image avatar = ready(owner.id(), PURPOSE);
		save(owner, "곧 떠나요", avatar.id(), null).andExpect(status().isNoContent());
		jdbc.update("update member set status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1 "
				+ "where id = ?", Timestamp.from(Instant.now().minus(Duration.ofDays(31))), owner.id());

		hardDelete.deleteExpired();

		assertThat(jdbc.queryForObject("select count(*) from member where id = ?", Long.class, owner.id())).isZero();
		assertThat(jdbc.queryForObject("select count(*) from member_feed_profile where member_id = ?", Long.class,
				owner.id())).isZero();
		assertThat(references(avatar.id())).isZero();
	}

	private ResultActions save(Account account, String bio, Long avatarAssetId, Long coverAssetId) throws Exception {
		return mvc.perform(patch("/api/v1/members/me/profile").cookie(account.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"bio":"%s","avatarAssetId":%s,"coverAssetId":%s}
				""".formatted(bio, avatarAssetId, coverAssetId)));
	}

	private ResultActions profile(Account viewer, Account target) throws Exception {
		return mvc.perform(get("/api/v1/members/profile").param("nickname", target.nickname())
			.param("tag", target.tag()).cookie(viewer.cookie()));
	}

	private int references(long assetId) {
		return jdbc.queryForObject("select reference_count from media_assets where id = ?", Integer.class, assetId);
	}

	// 원본과 썸네일 검증을 마친 상태로 저장한다 (PostAttachmentFixtures.ready와 같다)
	private Image ready(long memberId, String purpose) throws IOException {
		String key = UUID.randomUUID().toString();
		Path files = Files.createDirectories(storage.resolve("files"));
		Path original = copyFixture("sample.png", files.resolve(key + ".media"));
		Path thumbnail = copyFixture("sample.jpg", files.resolve(key + ".thumb"));
		long size = Files.size(original);
		Instant now = Instant.now();
		var asset = MediaAsset.create(memberId, null, purpose, "sample.png", "image/png", size,
			UUID.randomUUID().toString(), now);
		asset.begin(now);
		asset.received(new StoredUpload(size, SHA), now);
		asset.validated(new VerifiedMedia(key, "image/png", size, SHA, null, 1, 1, Files.size(thumbnail)), now);
		asset.temporaryRemoved(now);
		return new Image(saveAssets.save(asset).getId(), original, thumbnail);
	}

	private static Path copyFixture(String name, Path path) throws IOException {
		try (var fixture = FeedProfileScenarioTest.class.getResourceAsStream("/media/" + name)) {
			Files.copy(fixture, path);
		}
		return path;
	}

	private Account login() throws Exception {
		String email = "feed-profile-" + UUID.randomUUID() + "@example.com";
		String nickname = "보리" + UUID.randomUUID().toString().substring(0, 6);
		mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"email":"%s","password":"correct-password","nickname":"%s","verificationToken":"%s"}
				""".formatted(email, nickname, signUpTokens.issue(email))))
			.andExpect(status().isCreated());
		var login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"email":"%s","password":"correct-password"}
				""".formatted(email)))
			.andExpect(status().isOk()).andReturn();
		String body = login.getResponse().getContentAsString();
		Number id = JsonPath.read(body, "$.id");
		String tag = JsonPath.read(body, "$.tag");
		return new Account(id.longValue(), nickname, tag, login.getResponse().getCookie(AccessTokenCookie.NAME));
	}

	private record Account(long id, String nickname, String tag, Cookie cookie) {
	}

	private record Image(long id, Path original, Path thumbnail) {
	}
}
