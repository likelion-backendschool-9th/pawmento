package com.pawmento.community;

import static com.pawmento.community.PostAttachmentFixtures.copyFixture;
import static com.pawmento.media.domain.MediaUploadStatus.DELETED;
import static com.pawmento.media.domain.MediaUploadStatus.DELETING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.community.PostAttachmentFixtures.Image;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.media.application.port.in.CleanupMediaUseCase;
import com.pawmento.media.application.port.in.ProcessMediaWorkUseCase;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.application.port.out.ValidateMediaFilePort;
import com.pawmento.media.application.service.MediaWorkTransactions;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.json.JsonMapper;

@PawmentoSpringTest
@TestPropertySource(properties = "pawmento.report.snapshot-images.enabled=true")
@AutoConfigureMockMvc
class PostAttachmentScenarioTest {

	private static final String POSTS = "/api/v1/posts";
	private static final String MEDIA = "/api/v1/media";
	private static final String PURPOSE = "COMMUNITY_POST_ATTACHMENT";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@TempDir
	static Path storage;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("pawmento.media.root", storage::toString);
	}

	@Autowired MockMvc mvc;
	@Autowired SignUpTokens signUpTokens;
	@Autowired PetRegistrationPhotos registrationPhotos;
	@Autowired SaveMediaAssetPort saveAssets;
	@Autowired LoadMediaAssetPort loadAssets;
	@Autowired ProcessMediaWorkUseCase worker;
	@Autowired MediaWorkTransactions workTransactions;
	@Autowired ValidateMediaFilePort validator;
	@Autowired CleanupMediaUseCase cleanup;
	@Autowired JdbcTemplate jdbc;

	@Test
	@DisplayName("#361-S10 실제로 업로드한 이미지를 글에 붙이면 상세에 순서대로 나오고 두 목록에는 첫 썸네일이 나온다")
	void createPostWithOrderedImages() throws Exception {
		Member author = loginWithPet();
		long first = upload(author);
		long second = upload(author);
		drainWork();
		for (long id : List.of(first, second)) {
			mvc.perform(get(MEDIA + "/" + id).cookie(author.cookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("READY"));
		}
		long postId = create(author, List.of(second, first));

		mvc.perform(get(POSTS + "/" + postId).cookie(author.cookie()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.attachments.length()").value(2))
			.andExpect(jsonPath("$.attachments[0].assetId").value(second))
			.andExpect(jsonPath("$.attachments[1].assetId").value(first))
			.andExpect(jsonPath("$.attachments[0].contentUrl").value(path(postId, second, "content")));
		String thumbnail = path(postId, second, "thumbnail");
		for (String filter : List.of("category=CARE", "authorId=" + author.id())) {
			mvc.perform(get(POSTS + "?" + filter).cookie(author.cookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.posts[0].thumbnailUrl").value(thumbnail));
		}
		mvc.perform(get(thumbnail).cookie(author.cookie()))
			.andExpect(status().isOk())
			.andExpect(content().contentType("image/jpeg"));
	}

	@Test
	@DisplayName("#361-S11 로그인한 다른 회원은 연결된 파일만 보고 로그인하지 않으면 401이다")
	void readImagesThroughTheirPost() throws Exception {
		Member author = loginWithPet();
		Member reader = loginWithPet();
		var image = ready(author, null, PURPOSE);
		var unrelated = ready(author, null, PURPOSE);
		long postId = create(author, List.of(image.id()));
		create(author, List.of(unrelated.id()));

		String original = path(postId, image.id(), "content");
		String thumbnail = path(postId, image.id(), "thumbnail");
		mvc.perform(get(original).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(content().contentType("image/png"))
			.andExpect(content().bytes(Files.readAllBytes(image.original())))
			.andExpect(header().string("Cache-Control", "private, no-store"))
			.andExpect(header().string("X-Content-Type-Options", "nosniff"));
		mvc.perform(get(thumbnail).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(content().contentType("image/jpeg"))
			.andExpect(content().bytes(Files.readAllBytes(image.thumbnail())))
			.andExpect(header().string("Cache-Control", "private, no-store"));
		mvc.perform(head(thumbnail).cookie(reader.cookie()))
			.andExpect(status().isOk())
			.andExpect(header().longValue("Content-Length", Files.size(image.thumbnail())))
			.andExpect(content().bytes(new byte[0]));
		mvc.perform(get(original)).andExpect(status().isUnauthorized());
		mvc.perform(get(path(postId, unrelated.id(), "content")).cookie(reader.cookie()))
			.andExpect(status().isNotFound());

		mvc.perform(delete(POSTS + "/" + postId).cookie(author.cookie())).andExpect(status().isNoContent());
		mvc.perform(get(thumbnail).cookie(reader.cookie())).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("#864-S9 숨긴 글의 원본과 썸네일은 글쓴이와 다른 회원 모두 볼 수 없다")
	void rejectsImagesOnHiddenPost() throws Exception {
		Member author = loginWithPet();
		Member reader = loginWithPet();
		Member withoutPet = login();
		var image = ready(author, null, PURPOSE);
		long postId = create(author, List.of(image.id()));
		jdbc.update("UPDATE posts SET hidden_at = CURRENT_TIMESTAMP WHERE id = ?", postId);

		for (String variant : List.of("content", "thumbnail")) {
			String url = path(postId, image.id(), variant);
			mvc.perform(get(url).cookie(author.cookie())).andExpect(status().isNotFound());
			mvc.perform(get(url).cookie(reader.cookie())).andExpect(status().isNotFound());
			mvc.perform(get(url)).andExpect(status().isUnauthorized());
			mvc.perform(get(url).cookie(withoutPet.cookie()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PET_REQUIRED"));
		}
	}

	@Test
	@DisplayName("#361-S12 잘못된 첨부는 글과 참조를 저장하지 않는다")
	void rejectInvalidAttachmentsAtomically() throws Exception {
		Member author = loginWithPet();
		Member other = login();
		var valid = ready(author, null, PURPOSE);
		var foreign = ready(other, null, PURPOSE);
		var wrongPurpose = ready(author, 1L, "DIARY_ATTACHMENT");
		long pending = saveAssets.save(asset(author, null, PURPOSE, 1, Instant.now())).getId();

		write(author, null, List.of(1, 2, 3, 4, 5, 6)).andExpect(status().isBadRequest());
		write(author, null, List.of(valid.id(), valid.id())).andExpect(status().isBadRequest());
		write(author, null, List.of(String.valueOf(valid.id()))).andExpect(status().isBadRequest());
		write(author, null, List.of(valid.id(), foreign.id())).andExpect(status().isForbidden());
		write(author, null, List.of(valid.id(), pending)).andExpect(status().isConflict());
		write(author, null, List.of(valid.id(), wrongPurpose.id())).andExpect(status().isConflict());

		assertThat(jdbc.queryForObject("select count(*) from posts where author_id = ?", Long.class, author.id()))
			.isZero();
		assertThat(loadAssets.findById(valid.id()).orElseThrow().getReferenceCount()).isZero();
	}

	@Test
	@DisplayName("#361-S13 첨부를 생략하면 유지하고 교체하거나 비우면 빠진 참조를 해제한다")
	void keepReplaceAndClear() throws Exception {
		Member author = loginWithPet();
		var a = ready(author, null, PURPOSE);
		var b = ready(author, null, PURPOSE);
		long postId = create(author, List.of(a.id()));

		write(author, postId, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.attachments[0].assetId").value(a.id()));
		write(author, postId, List.of(b.id())).andExpect(status().isOk())
			.andExpect(jsonPath("$.attachments[0].assetId").value(b.id()));
		assertThat(loadAssets.findById(a.id()).orElseThrow().getReferenceCount()).isZero();

		write(author, postId, List.of()).andExpect(status().isOk())
			.andExpect(jsonPath("$.attachments").isEmpty());
		assertThat(loadAssets.findById(b.id()).orElseThrow().getReferenceCount()).isZero();
	}

	@Test
	@DisplayName("#498-S1 신고 후 글에서 뺀 이미지는 DELETED가 되고 원본과 썸네일은 보존된다")
	void editRetainsReportedImage() throws Exception {
		Member author = loginWithPet();
		Member reporter = login();
		long first = upload(author);
		long second = upload(author);
		drainWork();
		var removed = storedImage(first);
		long postId = create(author, List.of(first, second));
		long reportId = report(reporter, postId);

		write(author, postId, List.of(second)).andExpect(status().isOk());
		drainWork();

		assertRetained(removed);
		assertThat(jdbc.queryForList("""
				select asset_id from report_snapshot_attachment where report_id = ? order by sort_order
				""", Long.class, reportId)).containsExactly(first, second);
	}

	@Test
	@DisplayName("#498-S3 #498-S4 글을 지우면 신고된 이미지만 파일을 보존한다 (고침 #361-S14)")
	void deleteRetainsOnlyReportedImages() throws Exception {
		Member author = loginWithPet();
		Member reporter = login();
		var removable = ready(author, null, PURPOSE);
		var second = ready(author, null, PURPOSE);
		drainWork();
		long firstId = upload(author);
		// 검증 결과가 READY로 커밋된 뒤 임시 파일을 정리하기 직전까지 진행한다.
		var work = workTransactions.claim().orElseThrow();
		assertThat(work.assetId()).isEqualTo(firstId);
		var processing = loadAssets.findById(firstId).orElseThrow();
		var validated = validator.validate(processing, work.token());
		assertThat(workTransactions.success(work, validated.media(), validated.location())).isTrue();
		var first = storedImage(firstId);
		Path temporaryUpload = storage.resolve("tmp/uploads").resolve(processing.getTemporaryStorageKey() + ".upload");
		assertThat(temporaryUpload).exists();
		long unreportedPost = create(author, List.of(removable.id()));
		long reportedPost = create(author, List.of(first.id(), second.id()));
		report(reporter, reportedPost);

		var old = FileTime.from(Instant.now().minus(Duration.ofHours(48)));
		for (var retained : List.of(first, second)) {
			Files.setLastModifiedTime(retained.original(), old);
			Files.setLastModifiedTime(retained.thumbnail(), old);
		}
		for (long postId : List.of(reportedPost, unreportedPost)) {
			mvc.perform(delete(POSTS + "/" + postId).cookie(author.cookie())).andExpect(status().isNoContent());
			assertThat(jdbc.queryForObject("select count(*) from post_attachment where post_id = ?", Long.class, postId))
				.isZero();
		}
		for (var image : List.of(first, second, removable)) {
			assertThat(loadAssets.findById(image.id()).orElseThrow().getStatus()).isEqualTo(DELETING);
		}
		drainWork();
		assertThat(temporaryUpload).doesNotExist();

		// 이전 버전에서 남긴 임시 파일도 고아 파일 정리에서 회수한다.
		copyFixture("sample.png", temporaryUpload);
		Files.setLastModifiedTime(temporaryUpload, old);
		cleanup.cleanup();

		assertThat(temporaryUpload).doesNotExist();
		for (var retained : List.of(first, second)) {
			assertRetained(retained);
		}
		var deleted = loadAssets.findById(removable.id()).orElseThrow();
		assertThat(deleted.getStatus()).isEqualTo(DELETED);
		assertThat(deleted.getFilesRetainedAt()).isNull();
		assertThat(removable.original()).doesNotExist();
		assertThat(removable.thumbnail()).doesNotExist();
	}

	private void assertRetained(Image image) {
		var asset = loadAssets.findById(image.id()).orElseThrow();
		assertThat(asset.getStatus()).isEqualTo(DELETED);
		assertThat(asset.getFilesRetainedAt()).isNotNull();
		assertThat(image.original()).exists();
		assertThat(image.thumbnail()).exists();
	}

	private Image storedImage(long assetId) {
		var asset = loadAssets.findById(assetId).orElseThrow();
		String key = asset.getVerified().storageKey();
		Path files = storage.resolve("files");
		return new Image(assetId, files.resolve(key + ".media"), files.resolve(key + ".thumb"));
	}

	private long report(Member reporter, long postId) throws Exception {
		var result = mvc.perform(post("/api/v1/reports").cookie(reporter.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"targetType":"POST","targetId":%d,"reasonType":"HARMFUL"}
				""".formatted(postId))).andExpect(status().isCreated()).andReturn();
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.reportId")).longValue();
	}

	private long upload(Member author) throws Exception {
		byte[] image;
		try (var fixture = getClass().getResourceAsStream("/media/sample.png")) {
			image = fixture.readAllBytes();
		}
		var created = mvc.perform(post(MEDIA + "/uploads").cookie(author.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"purpose":"COMMUNITY_POST_ATTACHMENT","filename":"post.png","mimeType":"image/png","sizeBytes":%d}
				""".formatted(image.length)))
			.andExpect(status().isCreated()).andReturn();
		Number id = JsonPath.read(created.getResponse().getContentAsString(), "$.assetId");
		mvc.perform(multipart(MEDIA + "/" + id + "/content")
			.file(new MockMultipartFile("file", "post.png", "image/png", image))
			.cookie(author.cookie())
			.header("Origin", "http://localhost")
			.header("X-Pawmento-Upload", "1"))
			.andExpect(status().isAccepted());
		return id.longValue();
	}

	private void drainWork() {
		while (worker.processNext()) {
			// 다른 시나리오가 예약한 작업도 먼저 처리될 수 있다.
		}
	}

	private long create(Member author, List<Long> ids) throws Exception {
		var result = write(author, null, ids).andExpect(status().isCreated()).andReturn();
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.postId")).longValue();
	}

	private ResultActions write(Member author, Long postId, List<?> ids) throws Exception {
		var request = postId == null ? post(POSTS) : put(POSTS + "/" + postId);
		var body = new LinkedHashMap<String, Object>();
		body.put("category", "CARE");
		body.put("title", "제목");
		body.put("body", "본문");
		if (ids != null) {
			body.put("attachmentIds", ids);
		}
		return mvc.perform(request.cookie(author.cookie()).contentType(MediaType.APPLICATION_JSON)
			.content(JSON.writeValueAsString(body)));
	}

	private static String path(long postId, long assetId, String variant) {
		return POSTS + "/" + postId + "/attachments/" + assetId + "/" + variant;
	}

	private MediaAsset asset(Member author, Long petId, String purpose, long size, Instant now) {
		return MediaAsset.create(author.id(), petId, purpose, "sample.png", "image/png", size,
			UUID.randomUUID().toString(), now);
	}

	private Image ready(Member author, Long petId, String purpose) throws Exception {
		return PostAttachmentFixtures.ready(storage, saveAssets, author.id(), petId, purpose);
	}

	private Member loginWithPet() throws Exception {
		Member member = login();
		registrationPhotos.createReadyPet(member.id(), "콩이", "DOG", null);
		return member;
	}

	private Member login() throws Exception {
		String email = UUID.randomUUID() + "@example.com";
		mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s"}
				""".formatted(email, signUpTokens.issue(email))))
			.andExpect(status().isCreated());
		var login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"email":"%s","password":"correct-password"}
				""".formatted(email)))
			.andExpect(status().isOk()).andReturn();
		Number id = JsonPath.read(login.getResponse().getContentAsString(), "$.id");
		return new Member(id.longValue(), login.getResponse().getCookie(AccessTokenCookie.NAME));
	}

	private record Member(long id, Cookie cookie) {
	}

}
