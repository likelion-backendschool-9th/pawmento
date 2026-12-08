package com.pawmento.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.file.Path;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.media.application.exception.MediaAssetNotFoundException;
import com.pawmento.media.application.port.in.GetReportEvidenceMediaQuery;
import com.pawmento.media.application.port.in.GetReportEvidenceMediaUseCase;
import com.pawmento.media.application.port.in.ProcessMediaWorkUseCase;
import com.pawmento.media.application.port.out.CheckReportEvidenceAccessPort;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.application.port.out.ReadMediaFilePort;
import com.pawmento.media.domain.MediaUploadStatus;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.report.application.port.in.ClearReportSnapshotsUseCase;
import com.pawmento.report.application.port.in.PurgeExpiredReportSnapshotsUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.json.JsonMapper;

// 시나리오는 docs/admin/report-snapshot-images.md의 #865-S1~S4에 있다.
// 실제 파일을 올려 검증 작업까지 돌리므로 원본과 썸네일 바이트를 비교할 수 있다.
// 테스트마다 새 회원·글·신고를 만들고 그 신고만 읽는다
@PawmentoSpringTest
@TestPropertySource(properties = "pawmento.report.snapshot-images.enabled=true")
@AutoConfigureMockMvc
class AdminReportImageScenarioTest {

	private static final String POSTS = "/api/v1/posts";
	private static final String MEDIA = "/api/v1/media";
	private static final String ADMIN_REPORTS = "/api/v1/admin/reports";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@TempDir
	static Path storage;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("pawmento.media.root", storage::toString);
	}

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;
	@Autowired SignUpTokens signUpTokens;
	@Autowired PetRegistrationPhotos registrationPhotos;
	@Autowired ProcessMediaWorkUseCase worker;
	@Autowired LoadMediaAssetPort assets;
	@Autowired GetReportEvidenceMediaUseCase evidence;
	@Autowired ClearReportSnapshotsUseCase clearSnapshots;
	@Autowired PurgeExpiredReportSnapshotsUseCase purgeSnapshots;
	@Autowired PlatformTransactionManager transactionManager;

	// 한 HTTP 요청 안에서 report의 확인과 media의 확인 사이에 역할을 회수하려고 media의 확인 포트를 감싼다
	@MockitoSpyBean CheckReportEvidenceAccessPort evidenceAccess;

	// 본문을 보내지 않는 응답이 파일을 열지 않는지 본다
	@MockitoSpyBean ReadMediaFilePort mediaFiles;

	@Test
	@DisplayName("#865-S1 상세는 신고 당시 이미지를 순서대로, 이미지 없는 신고는 빈 배열을 준다")
	void detailListsSnapshotImagesInOrder() throws Exception {
		Member author = loginWithPet();
		Member reporter = login();
		long first = upload(author, "sample.png", "image/png");
		long second = upload(author, "sample.jpg", "image/jpeg");
		drainWork();
		long withImages = report(reporter, create(author, List.of(first, second)));
		long withoutImages = report(reporter, create(author, List.of()));
		Cookie admin = adminSession();

		mvc.perform(get(ADMIN_REPORTS + "/" + withImages).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.snapshot.images.length()").value(2))
			.andExpect(jsonPath("$.snapshot.images[0].assetId").value(first))
			.andExpect(jsonPath("$.snapshot.images[0].contentUrl").value(imagePath(withImages, first, "content")))
			.andExpect(jsonPath("$.snapshot.images[0].thumbnailUrl").value(imagePath(withImages, first, "thumbnail")))
			.andExpect(jsonPath("$.snapshot.images[1].assetId").value(second))
			.andExpect(jsonPath("$.snapshot.images[1].contentUrl").value(imagePath(withImages, second, "content")));
		mvc.perform(get(ADMIN_REPORTS + "/" + withoutImages).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.snapshot.images").isArray())
			.andExpect(jsonPath("$.snapshot.images").isEmpty());
	}

	@Test
	@DisplayName("#865-S2 작성자가 이미지를 빼고 관리자가 글을 숨겨도 관리자 경로는 신고 당시 원본·썸네일을 준다")
	void readsImagesAfterRemovalAndHide() throws Exception {
		Member author = loginWithPet();
		Member reporter = login();
		long first = upload(author, "sample.png", "image/png");
		long second = upload(author, "sample.jpg", "image/jpeg");
		drainWork();
		long postId = create(author, List.of(first, second));
		long reportId = report(reporter, postId);
		byte[] firstContent = bytes(attachmentPath(postId, first, "content"), author.cookie());
		byte[] firstThumbnail = bytes(attachmentPath(postId, first, "thumbnail"), author.cookie());
		byte[] secondContent = bytes(attachmentPath(postId, second, "content"), author.cookie());
		byte[] secondThumbnail = bytes(attachmentPath(postId, second, "thumbnail"), author.cookie());
		// 두 경로가 같은 파일이나 다른 이미지의 파일을 내보내면 아래 비교가 잡도록 서로 다른지 먼저 본다
		assertThat(firstContent).isNotEqualTo(firstThumbnail);
		assertThat(secondContent).isNotEqualTo(secondThumbnail);
		assertThat(firstContent).isNotEqualTo(secondContent);
		assertThat(firstThumbnail).isNotEqualTo(secondThumbnail);
		Cookie admin = adminSession();

		// 작업 처리가 돌기 전(DELETING)에도 읽는다
		write(author, postId, List.of(second)).andExpect(status().isOk());
		assertThat(assets.findById(first).orElseThrow().getStatus()).isEqualTo(MediaUploadStatus.DELETING);
		assertImage(admin, reportId, first, firstContent, firstThumbnail);

		drainWork();
		assertThat(assets.findById(first).orElseThrow().getFilesRetainedAt()).isNotNull();
		hide(admin, reportId, postId);

		assertImage(admin, reportId, first, firstContent, firstThumbnail);
		assertImage(admin, reportId, second, secondContent, secondThumbnail);
		mvc.perform(get(attachmentPath(postId, first, "content")).cookie(author.cookie()))
			.andExpect(status().isNotFound());
		mvc.perform(get(attachmentPath(postId, second, "content")).cookie(author.cookie()))
			.andExpect(status().isNotFound());
		clearInvocations(mediaFiles);
		mvc.perform(head(imagePath(reportId, second, "content")).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(header().longValue("Content-Length", secondContent.length));
		verify(mediaFiles, never()).open(anyString(), anyString());
	}

	@Test
	@DisplayName("#865-S2 작성자가 글을 지워도 관리자 경로는 신고 당시 이미지를 준다")
	void readsImagesAfterPostDeletion() throws Exception {
		Member author = loginWithPet();
		Member reporter = login();
		long image = upload(author, "sample.png", "image/png");
		drainWork();
		long postId = create(author, List.of(image));
		long reportId = report(reporter, postId);
		byte[] content = bytes(attachmentPath(postId, image, "content"), author.cookie());
		byte[] thumbnail = bytes(attachmentPath(postId, image, "thumbnail"), author.cookie());
		Cookie admin = adminSession();

		mvc.perform(delete(POSTS + "/" + postId).cookie(author.cookie())).andExpect(status().isNoContent());
		drainWork();

		assertThat(assets.findById(image).orElseThrow().getFilesRetainedAt()).isNotNull();
		assertImage(admin, reportId, image, content, thumbnail);
		mvc.perform(get(attachmentPath(postId, image, "content")).cookie(author.cookie()))
			.andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("#865-S3 관리자가 아니거나 신고와 관계없는 이미지는 열리지 않고, media 포트도 스스로 거절한다")
	void rejectsUnauthorizedAndUnrelatedImages() throws Exception {
		Member author = loginWithPet();
		Member reporter = login();
		long reported = upload(author, "sample.png", "image/png");
		long unreported = upload(author, "sample.jpg", "image/jpeg");
		drainWork();
		long reportId = report(reporter, create(author, List.of(reported)));
		long emptyReportId = report(reporter, create(author, List.of()));
		create(author, List.of(unreported));
		String path = imagePath(reportId, reported, "content");
		Long adminId = createMember(MemberRole.ADMIN);
		Cookie admin = session(adminId, MemberRole.ADMIN);

		mvc.perform(get(path)).andExpect(status().isUnauthorized());
		mvc.perform(get(path).cookie(reporter.cookie()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mvc.perform(get(path).cookie(admin)).andExpect(status().isOk());
		for (String other : List.of(imagePath(emptyReportId, reported, "content"),
				imagePath(reportId, unreported, "content"), imagePath(Long.MAX_VALUE, reported, "content"))) {
			mvc.perform(get(other).cookie(admin))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}

		// media 포트를 직접 불러도 관리자 권한과 신고·이미지 관계가 없으면 없음과 같이 거절한다
		for (var query : List.of(new GetReportEvidenceMediaQuery(reporter.id(), reportId, reported, false),
				new GetReportEvidenceMediaQuery(adminId, emptyReportId, reported, false),
				new GetReportEvidenceMediaQuery(adminId, reportId, unreported, false))) {
			assertThatThrownBy(() -> evidence.get(query)).isInstanceOf(MediaAssetNotFoundException.class);
		}
		try (var in = evidence.get(new GetReportEvidenceMediaQuery(adminId, reportId, reported, false))
			.content()
			.get()) {
			assertThat(in.readAllBytes()).isNotEmpty();
		}

		// 토큰은 ADMIN이어도 지금 DB 역할로 다시 본다
		jdbc.update("UPDATE member SET role = 'USER' WHERE id = ?", adminId);
		mvc.perform(get(path).cookie(admin)).andExpect(status().isForbidden());
		assertThatThrownBy(() -> evidence.get(new GetReportEvidenceMediaQuery(adminId, reportId, reported, false)))
			.isInstanceOf(MediaAssetNotFoundException.class);
	}

	@Test
	@DisplayName("#865-S3 media는 파일을 미리 열지 않고, 열 때마다 지금 권한과 보관본을 확인한 뒤에 연다")
	void opensFileWhereAccessIsChecked() throws Exception {
		Member author = loginWithPet();
		Member reporter = login();
		long image = upload(author, "sample.png", "image/png");
		drainWork();
		long reportId = report(reporter, create(author, List.of(image)));
		Long adminId = createMember(MemberRole.ADMIN);
		var query = new GetReportEvidenceMediaQuery(adminId, reportId, image, false);

		// 확인한 뒤 응답이 스트림을 열기 전에 역할이 회수되면, 열 때 다시 확인해 거절하고 파일을 열지 않는다 (PR #1021 리뷰)
		var revoked = evidence.get(query);
		jdbc.update("UPDATE member SET role = 'USER' WHERE id = ?", adminId);
		assertThatThrownBy(() -> revoked.content().get()).isInstanceOf(MediaAssetNotFoundException.class);

		// 권한이 있으면 열 때마다 읽힌다. 보관본이 정리된 뒤에 열려고 하면 거절된다
		jdbc.update("UPDATE member SET role = 'ADMIN' WHERE id = ?", adminId);
		var cleared = evidence.get(query);
		for (int i = 0; i < 2; i++) {
			try (var in = cleared.content().get()) {
				assertThat(in.readAllBytes()).isNotEmpty();
			}
		}
		new TransactionTemplate(transactionManager)
			.executeWithoutResult(status -> clearSnapshots.clearOfAuthor(author.id()));
		assertThatThrownBy(() -> cleared.content().get()).isInstanceOf(MediaAssetNotFoundException.class);
	}

	@Test
	@DisplayName("#865-S3 같은 요청에서 report 확인 뒤 media 확인 전에 관리자 역할이 회수되면 파일을 열지 않고 404다")
	void rechecksCurrentRoleWithinSameRequest() throws Exception {
		Member author = loginWithPet();
		Member reporter = login();
		long image = upload(author, "sample.png", "image/png");
		drainWork();
		long reportId = report(reporter, create(author, List.of(image)));
		Long adminId = createMember(MemberRole.ADMIN);
		Cookie admin = session(adminId, MemberRole.ADMIN);
		String path = imagePath(reportId, image, "content");
		mvc.perform(get(path).cookie(admin)).andExpect(status().isOk());
		clearInvocations(evidenceAccess);

		// 기본 웹 설정(요청 영속성 컨텍스트 유지)에서 report가 회원을 읽은 뒤, 따로 커밋된 변경으로 역할을 회수한다
		doAnswer(invocation -> {
			var revoke = new TransactionTemplate(transactionManager);
			revoke.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
			revoke.executeWithoutResult(
					status -> jdbc.update("UPDATE member SET role = 'USER' WHERE id = ?", adminId));
			return invocation.callRealMethod();
		}).when(evidenceAccess).canRead(adminId, reportId, image);

		mvc.perform(get(path).cookie(admin))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		verify(evidenceAccess).canRead(adminId, reportId, image);
	}

	@Test
	@DisplayName("#865-S3 양의 정수가 아닌 신고·이미지 id는 400 VALIDATION이다")
	void rejectsInvalidIds() throws Exception {
		Cookie admin = adminSession();
		for (String bad : List.of("0", "-1", "abc", "9223372036854775808")) {
			mvc.perform(get(URI.create(ADMIN_REPORTS + "/" + bad + "/images/1/content")).cookie(admin))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"))
				.andExpect(jsonPath("$.message").value("reportId는 양의 정수 신고 ID여야 해요."));
			mvc.perform(get(URI.create(ADMIN_REPORTS + "/1/images/" + bad + "/thumbnail")).cookie(admin))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"))
				.andExpect(jsonPath("$.message").value("assetId는 양의 정수 이미지 ID여야 해요."));
		}
	}

	@Test
	@DisplayName("#865-S4 작성자 탈퇴나 처리 1년으로 보관본이 정리되면 받아 둔 이미지 주소는 404다")
	void expiredSnapshotHidesImages() throws Exception {
		Member author = loginWithPet();
		Member reporter = login();
		long image = upload(author, "sample.png", "image/png");
		drainWork();
		long postId = create(author, List.of(image));
		long withdrawn = report(reporter, postId);
		long decided = report(login(), postId);
		Long adminId = createMember(MemberRole.ADMIN);
		Cookie admin = session(adminId, MemberRole.ADMIN);
		for (long reportId : List.of(withdrawn, decided)) {
			mvc.perform(get(imagePath(reportId, image, "content")).cookie(admin)).andExpect(status().isOk());
		}

		// 처리 1년이 지난 신고 (#649)
		jdbc.update("""
				UPDATE reports SET status = 'DISMISSED', processed_by = ?, processed_at = now() - interval '400 days',
				  resolution_note = '기각', version = version + 1
				WHERE id = ?
				""", adminId, decided);
		purgeSnapshots.purgeExpired();
		assertExpired(admin, decided, image);
		assertThatThrownBy(() -> evidence.get(new GetReportEvidenceMediaQuery(adminId, decided, image, false)))
			.isInstanceOf(MediaAssetNotFoundException.class);
		mvc.perform(get(imagePath(withdrawn, image, "content")).cookie(admin)).andExpect(status().isOk());

		// 작성자 탈퇴 30일 뒤 하드 삭제가 부르는 정리
		new TransactionTemplate(transactionManager)
			.executeWithoutResult(status -> clearSnapshots.clearOfAuthor(author.id()));
		assertExpired(admin, withdrawn, image);
	}

	private void assertExpired(Cookie admin, long reportId, long image) throws Exception {
		mvc.perform(get(ADMIN_REPORTS + "/" + reportId).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.snapshotExpired").value(true))
			.andExpect(jsonPath("$.snapshot").value(org.hamcrest.Matchers.nullValue()));
		for (String variant : List.of("content", "thumbnail")) {
			mvc.perform(get(imagePath(reportId, image, variant)).cookie(admin))
				.andExpect(status().isNotFound());
		}
	}

	private void assertImage(Cookie admin, long reportId, long assetId, byte[] content, byte[] thumbnail)
			throws Exception {
		mvc.perform(get(imagePath(reportId, assetId, "content")).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(header().string("X-Content-Type-Options", "nosniff"))
			.andExpect(header().string("Cache-Control", "private, no-store"))
			.andExpect(header().string("Content-Disposition",
					org.hamcrest.Matchers.startsWith("inline; filename=\"media-" + assetId + ".")))
			.andExpect(content().bytes(content));
		mvc.perform(get(imagePath(reportId, assetId, "thumbnail")).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(content().contentType("image/jpeg"))
			.andExpect(content().bytes(thumbnail));
	}

	private void hide(Cookie admin, long reportId, long postId) throws Exception {
		Long targetVersion = jdbc.queryForObject("SELECT version FROM posts WHERE id = ?", Long.class, postId);
		mvc.perform(patch(ADMIN_REPORTS + "/" + reportId).cookie(admin)
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"resolution":"RESOLVED","version":0,"targetVersion":%d,"note":"숨김"}
					""".formatted(targetVersion)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.targetState").value("HIDDEN"))
			.andExpect(jsonPath("$.snapshot.images.length()").value(2));
	}

	private byte[] bytes(String path, Cookie cookie) throws Exception {
		return mvc.perform(get(path).cookie(cookie))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsByteArray();
	}

	private static String imagePath(long reportId, long assetId, String variant) {
		return ADMIN_REPORTS + "/" + reportId + "/images/" + assetId + "/" + variant;
	}

	private static String attachmentPath(long postId, long assetId, String variant) {
		return POSTS + "/" + postId + "/attachments/" + assetId + "/" + variant;
	}

	private long report(Member reporter, long postId) throws Exception {
		MvcResult result = mvc.perform(post("/api/v1/reports").cookie(reporter.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"targetType":"POST","targetId":%d,"reasonType":"HARMFUL"}
					""".formatted(postId)))
			.andExpect(status().isCreated())
			.andReturn();
		return number(result, "$.reportId");
	}

	private long upload(Member author, String fixture, String mime) throws Exception {
		byte[] image;
		try (var in = getClass().getResourceAsStream("/media/" + fixture)) {
			image = in.readAllBytes();
		}
		MvcResult created = mvc.perform(post(MEDIA + "/uploads").cookie(author.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"purpose":"COMMUNITY_POST_ATTACHMENT","filename":"%s","mimeType":"%s","sizeBytes":%d}
					""".formatted(fixture, mime, image.length)))
			.andExpect(status().isCreated())
			.andReturn();
		long id = number(created, "$.assetId");
		mvc.perform(multipart(MEDIA + "/" + id + "/content")
			.file(new MockMultipartFile("file", fixture, mime, image))
			.cookie(author.cookie())
			.header("Origin", "http://localhost")
			.header("X-Pawmento-Upload", "1"))
			.andExpect(status().isAccepted());
		return id;
	}

	private void drainWork() {
		while (worker.processNext()) {
			// 다른 시나리오가 예약한 작업도 먼저 처리될 수 있다
		}
	}

	private long create(Member author, List<Long> ids) throws Exception {
		return number(write(author, null, ids).andExpect(status().isCreated()).andReturn(), "$.postId");
	}

	private ResultActions write(Member author, Long postId, List<Long> ids) throws Exception {
		var request = postId == null ? post(POSTS) : put(POSTS + "/" + postId);
		var body = new LinkedHashMap<String, Object>();
		body.put("category", "CARE");
		body.put("title", "제목");
		body.put("body", "본문");
		body.put("attachmentIds", ids);
		return mvc.perform(request.cookie(author.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content(JSON.writeValueAsString(body)));
	}

	private Member loginWithPet() throws Exception {
		Member member = login();
		registrationPhotos.createReadyPet(member.id(), "콩이", "DOG", null);
		return member;
	}

	private Member login() throws Exception {
		String email = "report-image-" + UUID.randomUUID() + "@example.com";
		mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s"}
					""".formatted(email, signUpTokens.issue(email))))
			.andExpect(status().isCreated());
		MvcResult login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","password":"correct-password"}
					""".formatted(email)))
			.andExpect(status().isOk())
			.andReturn();
		return new Member(number(login, "$.id"), login.getResponse().getCookie(AccessTokenCookie.NAME));
	}

	private Cookie adminSession() {
		return session(createMember(MemberRole.ADMIN), MemberRole.ADMIN);
	}

	// 토큰 세대를 회원 행과 비교하므로(#155-S2) 실제 회원 행을 만들고 그 회원의 토큰을 쓴다
	private Long createMember(MemberRole role) {
		return jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('image-' || gen_random_uuid() || '@example.com',
				  '이미지검사' || substr(md5(random()::text), 1, 8), '0001', ?, now())
				RETURNING id
				""", Long.class, role.name());
	}

	private Cookie session(Long memberId, MemberRole role) {
		return new Cookie(AccessTokenCookie.NAME, tokens.issue(memberId, role, 1));
	}

	private static long number(MvcResult result, String path) throws Exception {
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), path)).longValue();
	}

	private record Member(long id, Cookie cookie) {
	}

}
