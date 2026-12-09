package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.member.application.exception.DuplicateSocialAccountException;
import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.in.RecordLegacyLocationRevocationUseCase;
import com.pawmento.member.application.port.in.UnlinkSocialAccountsUseCase;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.application.port.out.UnlinkSocialAccountPort;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;
import com.pawmento.pet.application.port.in.UpdatePetProfilePhotoUseCase;
import com.pawmento.question.application.port.in.CreateQuestionAnswerCommand;
import com.pawmento.question.application.port.in.CreateQuestionAnswerUseCase;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptCommand;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptUseCase;
import com.pawmento.report.application.port.in.CreateReportCommand;
import com.pawmento.report.application.port.in.CreateReportUseCase;
import com.pawmento.report.application.port.out.LoadLatestReportPort;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)에 있다.
// 회원을 지우기 전에 그 회원의 작성물(S14)과 가족 없는 반려동물과 그 기록(S20)을 각 도메인의 정리 포트로 지우고,
// 회원·복구 토큰·소셜 계정·인증 기록을 지운다. 소셜 계정은 지우기 전에 연결 끊기 대상(social_unlink_retry)으로 옮겨 적는다.
// 같은 소셜 계정으로 새로 가입하면 그 계정의 끊기 대상 행을 가입과 같은 트랜잭션에서 지운다(S16).
// 도메인별 정리의 세부는 각 도메인의 *PurgeScenarioTest(#155-S31~S37)가, 제공자 호출과 재시도는 UnlinkSocialAccountsServiceTest가 확인한다.
// 가족이 남긴 기록은 가족 가입 없이 만들려고, 소유자로 쓴 뒤 작성자를 DB에서 바꾼다.
// 스케줄러는 기본으로 꺼져 있어 서비스를 직접 부른다. 제공자 연결 끊기는 받은 값을 적어 두는 가짜 포트로 대신한다.
// 파일 삭제는 보지 않으려고 media·엽서 작업자를 끈다
@Import(HardDeleteWithdrawnMembersTest.FakeUnlinkConfig.class)
@PawmentoSpringTest
class HardDeleteWithdrawnMembersTest {

	private static final String SHA = "a".repeat(64);

	@Autowired
	private HardDeleteWithdrawnMembersUseCase hardDelete;

	@Autowired
	private RecordLegacyLocationRevocationUseCase recordLegacyLocationRevocation;


	@Autowired
	private PetRegistrationPhotos createPet;

	@Autowired
	private UpdatePetProfilePhotoUseCase profilePhotos;

	@Autowired
	private CreateDiaryEntryUseCase createDiary;

	@Autowired
	private EnsureCurrentQuestionPromptUseCase prompts;

	@Autowired
	private CreateQuestionAnswerUseCase answers;

	@Autowired
	private CreatePostUseCase createPost;

	@Autowired
	private DeletePostUseCase deletePost;

	@Autowired
	private SaveMediaAssetPort saveMedia;

	@Autowired
	private CreateReportUseCase createReport;

	// 신고 저장소 어댑터. 평소엔 진짜를 부르고, #583 테스트에서만 접수가 보관본을 읽은 뒤 멈추게 한다
	@Autowired
	private LoadLatestReportPort latestReports;

	@Autowired
	private SaveMemberPort saveMemberPort;

	@Autowired
	private UnlinkSocialAccountsUseCase unlinkSocialAccounts;

	@Autowired
	private FakeUnlink fakeUnlink;

	@TestConfiguration
	static class FakeUnlinkConfig {

		@Bean
		@Primary
		FakeUnlink fakeUnlink() {
			return new FakeUnlink();
		}

	}

	// 카카오·구글을 부르지 않고 받은 값만 적어 두고 끊었다고 대답한다
	static class FakeUnlink implements UnlinkSocialAccountPort {

		private final List<String> calls = new CopyOnWriteArrayList<>();

		@Override
		public UnlinkResult unlink(AuthProvider provider, String providerUserId, String refreshToken) {
			calls.add(provider + ":" + providerUserId);
			return UnlinkResult.UNLINKED;
		}

	}

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#155-S14 (회원·작성물 삭제 부분) 탈퇴한 지 31일 지난 회원은 복구 토큰·소셜 계정·약관 동의 이력·인증 기록과 함께 지워지고, 가족 반려동물에 남긴 다이어리·지도 핀·답변·산책·엽서와 글이 모두 없어진다. 반려동물과 그 프로필 사진, 다른 가족의 기록, 질문 진행은 그대로다(Q8·Q9)")
	void expiredMemberIsDeleted() {
		Long a = member();
		Long e = member();
		String email = jdbcTemplate.queryForObject("select email from member where id = ?", String.class, a);
		createPet.createReadyPet(a, "콩이", "DOG", null);
		long haru = createPet.createReadyPet(e, "하루", "DOG", null).petId();
		// A가 올린 하루의 프로필 사진. 소유자만 붙일 수 있어 E로 붙인 뒤 올린 사람을 A로 바꾼다
		long profilePhoto = asset(e, haru, "PET_PROFILE");
		profilePhotos.update(new UpdatePetProfilePhotoUseCase.Command(e, haru, profilePhoto));
		uploadedBy(profilePhoto, a);
		long diaryPhoto = asset(e, haru, "DIARY_ATTACHMENT");
		long aDiary = diary(e, haru, diaryPhoto);
		writtenBy(aDiary, a);
		long eDiary = diary(e, haru);
		long prompt = prompts.ensure(new EnsureCurrentQuestionPromptCommand(e, haru)).current().prompt().promptId();
		long aAnswer = answers.create(new CreateQuestionAnswerCommand(e, haru, prompt, "공을 쫓은 날", List.of()))
			.answer()
			.answerId();
		jdbcTemplate.update("update question_answer set author_member_id = ? where id = ?", a, aAnswer);
		var promptsBefore = rows("select id, completed_at from question_prompt where pet_id = ? order by id", haru);
		var progressBefore = rows("select * from question_progress where pet_id = ? order by mode", haru);
		long aWalk = walk(haru, a);
		long aPostcard = postcard(haru, a);
		long postPhoto = postImage(a);
		createPost.create(new CreatePostCommand(a, "CARE", "산책 사진", "본문", List.of(postPhoto)));
		long aDeletedPost = createPost.create(new CreatePostCommand(a, "LIFE", "지운 글", "본문"));
		deletePost.delete(new DeletePostCommand(a, aDeletedPost));
		recordLegacyLocationRevocation.record(a);
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at)
				values (?, 'KAKAO', ?, now())
				""", a, "kakao-" + UUID.randomUUID());
		jdbcTemplate.update("""
				insert into member_restore_token (member_id, token_hash, auth_version, expires_at, created_at)
				values (?, ?, 2, now(), now())
				""", a, UUID.randomUUID().toString().replace("-", ""));
		// member_consent는 FK가 없어 지우지 않으면 조용히 남는다 (#506, #519 리뷰)
		jdbcTemplate.update("""
				insert into member_consent (member_id, item, item_version, agreed_at)
				values (?, 'TERMS_OF_SERVICE', 1, now()), (?, 'PRIVACY', 1, now())
				""", a, a);
		// 위치 동의 전체 철회 작업은 회원을 외래 키로 가리켜, 지우지 않으면 회원 삭제가 막힌다 (#774)
		jdbcTemplate.update("""
				insert into location_revocation (member_id, idempotency_key, expected_revision, status, created_at)
				values (?, ?, 0, 'PROCESSING', now())
				""", a, UUID.randomUUID());
		// 소셜 연결 요청 확인값도 회원을 외래 키로 가리킨다 (#109)
		jdbcTemplate.update("""
				insert into social_link_state (member_id, provider, state_hash, browser_hash, expires_at)
				values (?, 'KAKAO', ?, ?, now() + interval '10 minutes')
				""", a, UUID.randomUUID().toString().replace("-", ""), SHA);
		// 인증 기록은 회원 id가 아니라 이메일로 남는다
		jdbcTemplate.update("""
				insert into email_verification (email, purpose, code_hash, send_id, failed_attempts, code_expires_at, sent_at)
				values (?, 'PASSWORD_RESET', ?, ?, 0, now(), now())
				""", email, SHA, UUID.randomUUID().toString());

		hardDelete.deleteExpired();

		assertThat(count("select count(*) from member where id = ?", a)).as("회원").isZero();
		assertThat(count("select count(*) from social_account where member_id = ?", a)).as("소셜 계정").isZero();
		assertThat(count("select count(*) from member_restore_token where member_id = ?", a)).as("복구 토큰").isZero();
		assertThat(count("select count(*) from member_consent where member_id = ?", a)).as("동의 이력").isZero();
		assertThat(count("select count(*) from location_revocation where member_id = ?", a)).as("위치 전체 철회 작업").isZero();
		assertThat(count("select count(*) from legacy_location_revocation_receipt where member_id = ?", a))
			.as("구 위치 철회 요청 대조 기록").isZero();
		assertThat(count("select count(*) from social_link_state where member_id = ?", a)).as("소셜 연결 요청").isZero();
		assertThat(jdbcTemplate.queryForObject("select count(*) from email_verification where email = ?", Long.class,
				email)).as("인증 기록").isZero();
		assertThat(count("select count(*) from posts where author_id = ?", a)).as("글(이미 지운 글 포함, Q5)").isZero();
		assertThat(status(postPhoto)).as("글 사진").isEqualTo("DELETING");
		assertThat(count("select count(*) from diary_entries where id = ?", aDiary)).as("A의 다이어리").isZero();
		assertThat(count("select count(*) from diary_location where diary_id = ?", aDiary)).as("지도 핀").isZero();
		assertThat(status(diaryPhoto)).as("다이어리 사진").isEqualTo("DELETING");
		assertThat(count("select count(*) from question_answer where id = ?", aAnswer)).as("A의 답변").isZero();
		assertThat(rows("select id, completed_at from question_prompt where pet_id = ? order by id", haru))
			.as("질문 배정과 완료 시각(Q8)")
			.isEqualTo(promptsBefore);
		assertThat(rows("select * from question_progress where pet_id = ? order by mode", haru)).as("질문 진행(Q8)")
			.isEqualTo(progressBefore);
		assertThat(count("select count(*) from walks where id = ?", aWalk)).as("A의 산책").isZero();
		assertThat(count("select count(*) from walk_points where walk_id = ?", aWalk)).as("A의 좌표").isZero();
		assertThat(count("select count(*) from postcards where id = ?", aPostcard)).as("A의 엽서").isZero();
		assertThat(count("select count(*) from pets where id = ?", haru)).as("하루").isEqualTo(1L);
		assertThat(status(profilePhoto)).as("하루의 프로필 사진(Q9)").isEqualTo("READY");
		assertThat(count("select count(*) from diary_entries where id = ?", eDiary)).as("E의 다이어리").isEqualTo(1L);
	}

	@Test
	@DisplayName("#155-S14 (끊기 대상 부분) 지운 회원의 카카오·구글 계정은 시도 0회로 끊기 대상에 남고, 같은 계정의 예전 행은 이번 행으로 바뀐다")
	void deletedSocialAccountsAreQueuedForUnlink() {
		Long a = member();
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));
		String kakaoId = "kakao-" + UUID.randomUUID();
		String googleId = "google-" + UUID.randomUUID();
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at)
				values (?, 'KAKAO', ?, now())
				""", a, kakaoId);
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at, encrypted_refresh_token)
				values (?, 'GOOGLE', ?, now(), 'encrypted-google-token')
				""", a, googleId);
		// 같은 카카오 계정으로 예전에 가입했다 지워진 회원의 끊기가 실패해 남아 있다
		jdbcTemplate.update("""
				insert into social_unlink_retry (provider, provider_user_id, encrypted_token, attempts, created_at)
				values ('KAKAO', ?, null, 2, now() - interval '1 day')
				""", kakaoId);

		hardDelete.deleteExpired();

		assertThat(count("select count(*) from member where id = ?", a)).as("회원").isZero();
		List<Map<String, Object>> queued = jdbcTemplate.queryForList("""
				select provider, encrypted_token, attempts from social_unlink_retry
				where provider_user_id in (?, ?) order by provider
				""", kakaoId, googleId);
		assertThat(queued).as("끊기 대상")
			.extracting(row -> row.get("provider"), row -> row.get("encrypted_token"), row -> row.get("attempts"))
			.containsExactly(
					tuple("GOOGLE", "encrypted-google-token", 0),
					tuple("KAKAO", null, 0));
	}

	@Test
	@DisplayName("#155-S14 (끊기 부분) 하드 삭제 작업은 회원을 지운 뒤 같은 작업에서 그 회원의 카카오 연결을 회원번호로 한 번 끊고 대기열을 비운다")
	void deletedMemberIsUnlinkedInSameRun() {
		Long a = member();
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));
		String kakaoId = "kakao-" + UUID.randomUUID();
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at)
				values (?, 'KAKAO', ?, now())
				""", a, kakaoId);

		// 스케줄러(HardDeleteScheduler.run)와 같은 순서로 부른다
		hardDelete.deleteExpired();
		unlinkSocialAccounts.unlinkPending();

		assertThat(count("select count(*) from member where id = ?", a)).as("회원").isZero();
		assertThat(fakeUnlink.calls).as("카카오 연결 끊기").containsOnlyOnce("KAKAO:" + kakaoId);
		assertThat(count("select count(*) from social_unlink_retry where provider_user_id = ?", kakaoId)).as("끊기 대기")
			.isZero();
	}

	@Test
	@DisplayName("#155-S15 탈퇴한 지 29일인 회원은 그대로 남고, 마감이 지났어도 소유한 반려동물에 가족이 남아 있으면 아무것도 지우지 않고 건너뛴다")
	void notExpiredOrPetWithFamilyIsKept() {
		Long b = member();
		withdrawAt(b, Instant.now().minus(Duration.ofDays(29)));
		// 탈퇴(#383)가 소유권 넘기기(#420)보다 먼저 머지된 사이에 탈퇴해 가족이 남은 소유자 (#571 리뷰)
		Long c = member();
		Long family = member();
		long pet = createPet.createReadyPet(c, "콩이", "DOG", null).petId();
		long ownerDiary = diary(c, pet);
		long familyDiary = diary(c, pet);
		writtenBy(familyDiary, family);
		jdbcTemplate.update("insert into pet_family_members (pet_id, member_id, joined_at) values (?, ?, now())", pet,
				family);
		withdrawAt(c, Instant.now().minus(Duration.ofDays(31)));
		hardDelete.deleteExpired();

		assertThat(statusOf(b)).as("마감 전").isEqualTo("WITHDRAWN");
		assertThat(statusOf(c)).as("가족이 남은 반려동물의 소유자").isEqualTo("WITHDRAWN");
		assertThat(count("select count(*) from pets where id = ?", pet)).as("반려동물").isEqualTo(1L);
		assertThat(jdbcTemplate.queryForObject("select count(*) from diary_entries where id in (?, ?)", Long.class,
				ownerDiary, familyDiary)).as("소유자와 가족의 다이어리").isEqualTo(2L);
	}

	@Test
	@DisplayName("#155-S20 가족 없는 반려동물은 소유자와 예전 가족이 남긴 다이어리·지도 핀·답변·질문 배정·진행 위치·산책·좌표·엽서와 함께 없어지고, 프로필 사진은 참조가 풀려 DELETING이다. 다른 회원의 반려동물과 기록은 그대로다")
	void ownedPetIsDeletedWithItsRecords() {
		Long a = member();
		Long formerFamily = member();
		Long other = member();
		long kongi = createPet.createReadyPet(a, "콩이", "DOG", null).petId();
		long profilePhoto = asset(a, kongi, "PET_PROFILE");
		profilePhotos.update(new UpdatePetProfilePhotoUseCase.Command(a, kongi, profilePhoto));
		long diaryPhoto = asset(a, kongi, "DIARY_ATTACHMENT");
		long ownerDiary = diary(a, kongi, diaryPhoto);
		long familyDiary = diary(a, kongi);
		writtenBy(familyDiary, formerFamily);
		long prompt = prompts.ensure(new EnsureCurrentQuestionPromptCommand(a, kongi)).current().prompt().promptId();
		long familyAnswer = answers.create(new CreateQuestionAnswerCommand(a, kongi, prompt, "공을 쫓은 날", List.of()))
			.answer()
			.answerId();
		jdbcTemplate.update("update question_answer set author_member_id = ? where id = ?", formerFamily, familyAnswer);
		// 산책·좌표와 질문 배정·진행 위치는 pets를 가리키는 외래 키가 없어 정리가 빠져도 반려동물 삭제가 성공한다.
		// 반려동물 행만 보지 않고 각 행을 직접 확인한다 (#564 리뷰)
		long familyWalk = walk(kongi, formerFamily);
		long familyPostcard = postcard(kongi, formerFamily);
		long bori = createPet.createReadyPet(other, "보리", "DOG", null).petId();
		long otherDiary = diary(other, bori);
		long otherWalk = walk(bori, other);
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));

		hardDelete.deleteExpired();

		assertThat(count("select count(*) from member where id = ?", a)).as("회원").isZero();
		assertThat(count("select count(*) from pets where id = ?", kongi)).as("콩이").isZero();
		assertThat(count("select count(*) from diary_entries where pet_id = ?", kongi)).as("다이어리").isZero();
		assertThat(jdbcTemplate.queryForObject("select count(*) from diary_location where diary_id in (?, ?)",
				Long.class, ownerDiary, familyDiary)).as("지도 핀").isZero();
		assertThat(count("select count(*) from question_answer where pet_id = ?", kongi)).as("답변").isZero();
		assertThat(count("select count(*) from question_prompt where pet_id = ?", kongi)).as("질문 배정").isZero();
		assertThat(count("select count(*) from question_progress where pet_id = ?", kongi)).as("진행 위치").isZero();
		assertThat(count("select count(*) from walks where pet_id = ?", kongi)).as("산책").isZero();
		assertThat(count("select count(*) from walk_points where walk_id = ?", familyWalk)).as("좌표").isZero();
		assertThat(count("select count(*) from postcards where id = ?", familyPostcard)).as("엽서").isZero();
		assertThat(status(diaryPhoto)).as("다이어리 사진").isEqualTo("DELETING");
		assertThat(status(profilePhoto)).as("프로필 사진").isEqualTo("DELETING");
		assertThat(count("select count(*) from pets where id = ?", bori)).as("다른 회원의 반려동물").isEqualTo(1L);
		assertThat(count("select count(*) from diary_entries where id = ?", otherDiary)).as("다른 회원의 다이어리")
			.isEqualTo(1L);
		assertThat(count("select count(*) from walk_points where walk_id = ?", otherWalk)).as("다른 회원의 좌표")
			.isEqualTo(2L);
	}

	@Test
	@DisplayName("#155-S20 [장애] 반려동물 정리 중 하나가 실패하면 그 회원의 삭제 전체가 롤백되어 기록·사진 상태·참조 수·삭제 작업이 그대로이고, 다음 실행에서 지워진다")
	void failedPetCleanupRollsBackWholeMember() {
		Long a = member();
		long kongi = createPet.createReadyPet(a, "콩이", "DOG", null).petId();
		long profilePhoto = asset(a, kongi, "PET_PROFILE");
		profilePhotos.update(new UpdatePetProfilePhotoUseCase.Command(a, kongi, profilePhoto));
		long diaryPhoto = asset(a, kongi, "DIARY_ATTACHMENT");
		long diary = diary(a, kongi, diaryPhoto);
		prompts.ensure(new EnsureCurrentQuestionPromptCommand(a, kongi));
		long walk = walk(kongi, a);
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));
		assertThat(count("select count(*) from question_progress where pet_id = ?", kongi)).as("진행 위치").isPositive();
		// 질문 진행 위치 삭제는 반려동물 정리의 중간(다이어리 다음, 반려동물 행 앞)이다. 그 반려동물에서만 실패시킨다
		String trigger = "block_progress_delete_" + kongi;
		jdbcTemplate.execute("""
				create or replace function %s() returns trigger language plpgsql as $$
				begin raise exception 'blocked for test'; end $$
				""".formatted(trigger));
		jdbcTemplate.execute("create trigger %s before delete on question_progress for each row when (old.pet_id = %d)"
			.formatted(trigger, kongi) + " execute function " + trigger + "()");
		try {
			hardDelete.deleteExpired();
		}
		finally {
			jdbcTemplate.execute("drop trigger if exists %s on question_progress".formatted(trigger));
			jdbcTemplate.execute("drop function if exists %s()".formatted(trigger));
		}

		assertThat(statusOf(a)).as("회원").isEqualTo("WITHDRAWN");
		assertThat(count("select count(*) from pets where id = ?", kongi)).as("반려동물").isEqualTo(1L);
		assertThat(count("select count(*) from diary_entries where id = ?", diary)).as("다이어리").isEqualTo(1L);
		assertThat(count("select count(*) from diary_location where diary_id = ?", diary)).as("지도 핀").isEqualTo(1L);
		assertThat(count("select count(*) from walks where id = ?", walk)).as("산책").isEqualTo(1L);
		assertThat(count("select count(*) from walk_points where walk_id = ?", walk)).as("좌표").isEqualTo(2L);
		for (long photo : List.of(diaryPhoto, profilePhoto)) {
			assertThat(status(photo)).as("사진 %d 상태", photo).isEqualTo("READY");
			assertThat(count("select reference_count from media_assets where id = ?", photo)).as("사진 %d 참조 수", photo)
				.isEqualTo(1L);
			assertThat(count("select count(*) from media_validation_jobs where asset_id = ? and kind = 'DELETE'", photo))
				.as("사진 %d 삭제 작업", photo)
				.isZero();
		}

		hardDelete.deleteExpired();

		assertThat(count("select count(*) from member where id = ?", a)).as("다시 실행한 뒤 회원").isZero();
		assertThat(count("select count(*) from pets where id = ?", kongi)).as("다시 실행한 뒤 반려동물").isZero();
		assertThat(count("select count(*) from walks where id = ?", walk)).as("다시 실행한 뒤 산책").isZero();
		assertThat(status(diaryPhoto)).as("다시 실행한 뒤 다이어리 사진").isEqualTo("DELETING");
	}

	@Test
	@DisplayName("#155-S29 회원 글에 대한 처리된 신고와 처리 대기 신고는 행·상태·대상 작성자가 남고 보관본 제목·본문이 비며 snapshot_cleared_at이 적힌다. 그 회원이 한 신고는 그대로다(Q6·Q7)")
	void reportSnapshotsAreCleared() {
		Long a = member();
		Long r = member();
		Long s = member();
		Long x = member();
		createPet.createReadyPet(a, "콩이", "DOG", null);
		createPet.createReadyPet(x, "보리", "DOG", null);
		long resolvedPost = createPost.create(new CreatePostCommand(a, "CARE", "신고된 글", "본문"));
		long pendingPost = createPost.create(new CreatePostCommand(a, "LIFE", "또 신고된 글", "본문"));
		long otherPost = createPost.create(new CreatePostCommand(x, "CARE", "A가 신고한 글", "본문"));
		long resolved = report(r, resolvedPost);
		// 처리 완료 행은 처리 필드 셋이 함께 있어야 한다(#92 ck_reports_processed_fields)
		jdbcTemplate.update("""
				update reports set status = 'RESOLVED', processed_by = 1, processed_at = now(), resolution_note = '처리'
				where id = ?""", resolved);
		long pending = report(s, pendingPost);
		long byA = report(a, otherPost);
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));

		hardDelete.deleteExpired();

		assertThat(count("select count(*) from member where id = ?", a)).as("회원").isZero();
		assertThat(jdbcTemplate.queryForList("""
				select id, status, target_author_id, snapshot_title, snapshot_body, snapshot_cleared_at is not null as cleared
				from reports where id in (?, ?) order by id
				""", resolved, pending))
			.as("A 글에 대한 신고(Q6)")
			.extracting(row -> row.get("status"), row -> row.get("target_author_id"), row -> row.get("snapshot_title"),
					row -> row.get("snapshot_body"), row -> row.get("cleared"))
			.containsExactly(
					tuple("RESOLVED", a, null, null, true),
					tuple("PENDING", a, null, null, true));
		assertThat(jdbcTemplate.queryForMap("""
				select reporter_id, snapshot_title, snapshot_cleared_at is null as kept from reports where id = ?
				""", byA))
			.as("A가 한 신고(Q7)")
			.containsEntry("reporter_id", a)
			.containsEntry("snapshot_title", "A가 신고한 글")
			.containsEntry("kept", true);
	}

	@Test
	@DisplayName("#155-S29 [동시성] 신고 접수가 탈퇴 회원 글의 보관본을 읽은 뒤 하드 삭제가 끼어들면, 하드 삭제는 작성자 회원 행에서 접수 커밋을 기다린 뒤 그 신고의 보관본까지 비운다 (#583)")
	void reportInProgressDoesNotKeepSnapshot() throws Exception {
		Long a = member();
		Long r = member();
		createPet.createReadyPet(a, "콩이", "DOG", null);
		long post = createPost.create(new CreatePostCommand(a, "CARE", "탈퇴 직전 글", "본문"));
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));
		CountDownLatch read = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		// 접수가 작성자를 잡고 보관본을 읽은 뒤, 저장 직전(재신고 확인)에서 멈춘다
		Mockito.doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			read.countDown();
			awaitQuietly(release);
			return result;
		}).when(latestReports).findLatest(any(), eq(post), eq(r));

		long reportId;
		try (var executor = Executors.newFixedThreadPool(2)) {
			Future<Long> reporting = executor.submit(() -> report(r, post));
			assertThat(read.await(5, TimeUnit.SECONDS)).isTrue();

			Future<Integer> deleting = executor.submit(() -> hardDelete.deleteExpired());
			blockedOnMemberLock();
			assertThat(deleting.isDone()).as("하드 삭제는 접수 커밋을 기다린다").isFalse();

			release.countDown();
			reportId = reporting.get(10, TimeUnit.SECONDS);
			deleting.get(10, TimeUnit.SECONDS);
		}

		assertThat(count("select count(*) from member where id = ?", a)).as("회원").isZero();
		assertThat(jdbcTemplate.queryForMap("""
				select target_author_id, snapshot_title, snapshot_body, snapshot_cleared_at is not null as cleared
				from reports where id = ?
				""", reportId))
			.as("끼어든 신고의 보관본")
			.containsEntry("target_author_id", a)
			.containsEntry("snapshot_title", null)
			.containsEntry("snapshot_body", null)
			.containsEntry("cleared", true);
	}

	@Test
	@DisplayName("#155-S30 A가 올린 사진을 다른 회원의 기록도 참조하면 A의 다이어리 쪽 참조만 풀리고 사진은 READY로 남는다")
	void sharedPhotoStaysReady() {
		Long a = member();
		Long e = member();
		long haru = createPet.createReadyPet(e, "하루", "DOG", null).petId();
		long photo = asset(e, haru, "DIARY_ATTACHMENT");
		long aDiary = diary(e, haru, photo);
		writtenBy(aDiary, a);
		uploadedBy(photo, a);
		// API로는 다른 회원이 A의 사진을 붙일 수 없어(MediaReferenceOwnership) 참조 행을 직접 넣는다
		long eDiary = diary(e, haru);
		jdbcTemplate.update("insert into diary_attachments (diary_id, asset_id, sort_order) values (?, ?, 0)", eDiary,
				photo);
		jdbcTemplate.update("update media_assets set reference_count = reference_count + 1 where id = ?", photo);
		withdrawAt(a, Instant.now().minus(Duration.ofDays(31)));

		hardDelete.deleteExpired();

		assertThat(count("select count(*) from diary_entries where id = ?", aDiary)).as("A의 다이어리").isZero();
		assertThat(status(photo)).as("사진").isEqualTo("READY");
		assertThat(count("select reference_count from media_assets where id = ?", photo)).as("남은 참조").isEqualTo(1L);
		assertThat(count("select count(*) from diary_attachments where diary_id = ?", eDiary)).as("E 기록의 참조")
			.isEqualTo(1L);
	}

	@Test
	@DisplayName("#155-S16 끊기 대기 중인 카카오 계정으로 새 회원이 처음 소셜 가입하면 가입과 함께 그 대기 행이 없어진다")
	void socialSignUpCancelsPendingUnlink() {
		String kakaoId = "kakao-" + UUID.randomUUID();
		queueUnlink(kakaoId);

		Member n = saveMemberPort.saveSocial(socialMember(), AuthProvider.KAKAO, kakaoId);

		assertThat(count("select count(*) from social_unlink_retry where provider_user_id = ?", kakaoId)).as("끊기 대기")
			.isZero();
		assertThat(count("select count(*) from social_account where member_id = ?", n.getId())).as("새 회원의 소셜 계정")
			.isEqualTo(1L);
	}

	@Test
	@DisplayName("#155-S16 [장애] 소셜 가입이 실패해 롤백되면 끊기 대기 행도 그대로 남는다")
	void failedSocialSignUpKeepsPendingUnlink() {
		String kakaoId = "kakao-" + UUID.randomUUID();
		saveMemberPort.saveSocial(socialMember(), AuthProvider.KAKAO, kakaoId);
		// 가입과 하드 삭제 작업이 엇갈려 이미 연결된 계정의 대기 행이 남아 있다
		queueUnlink(kakaoId);

		assertThatThrownBy(() -> saveMemberPort.saveSocial(socialMember(), AuthProvider.KAKAO, kakaoId))
			.isInstanceOf(DuplicateSocialAccountException.class);

		assertThat(count("select count(*) from social_unlink_retry where provider_user_id = ?", kakaoId)).as("끊기 대기")
			.isEqualTo(1L);
	}

	// 검증을 마친 사진을 DB에 만든다
	private long asset(Long uploader, long petId, String purpose) {
		Instant now = Instant.now().minusSeconds(60);
		MediaAsset asset = MediaAsset.create(uploader, petId, purpose, "photo.png", "image/png", 10,
				UUID.randomUUID().toString(), now);
		asset.begin(now);
		asset.received(new StoredUpload(10, SHA), now);
		asset.validated(new VerifiedMedia(UUID.randomUUID().toString(), "image/png", 10, SHA, null, 1, 1, 5L), now);
		return saveMedia.save(asset).getId();
	}

	// 글에 붙일 수 있는 상태(검증을 마치고 임시 파일을 지운 상태)의 이미지를 만든다
	private long postImage(Long uploader) {
		Instant now = Instant.now().minusSeconds(60);
		MediaAsset asset = MediaAsset.create(uploader, null, "COMMUNITY_POST_ATTACHMENT", "photo.png", "image/png", 10,
				UUID.randomUUID().toString(), now);
		asset.begin(now);
		asset.received(new StoredUpload(10, SHA), now);
		asset.validated(new VerifiedMedia(UUID.randomUUID().toString(), "image/png", 10, SHA, null, 1, 1, 5L), now);
		asset.temporaryRemoved(now);
		return saveMedia.save(asset).getId();
	}

	private void uploadedBy(long assetId, Long memberId) {
		jdbcTemplate.update("update media_assets set uploader_member_id = ? where id = ?", memberId, assetId);
	}

	// 위치(지도 핀)가 있는 다이어리를 만든다. 사진을 주면 첨부한다
	private long diary(Long writer, long petId, Long... photos) {
		return createDiary.create(new CreateDiaryEntryCommand(writer, petId, "산책했다", LocalDate.of(2026, 11, 17),
				new DiaryWriteFeatures(List.of(photos), DiaryLocationChange.manual(37.5, 127.0, "공원")), "산책"))
			.diaryId();
	}

	// 가족이 쓴 것처럼 다이어리와 지도 핀의 작성자를 함께 바꾼다
	private void writtenBy(long diaryId, Long memberId) {
		jdbcTemplate.update("update diary_entries set created_by = ? where id = ?", memberId, diaryId);
		jdbcTemplate.update("update diary_location set created_by = ? where diary_id = ?", memberId, diaryId);
	}

	private long walk(long petId, Long memberId) {
		long walkId = jdbcTemplate.queryForObject("""
				insert into walks (pet_id, created_by, started_at, ended_at, last_activity_at, created_at, updated_at)
				values (?, ?, now() - interval '1 hour', now() - interval '30 minutes', now(), now(), now()) returning id
				""", Long.class, petId, memberId);
		jdbcTemplate.update("""
				insert into walk_points (walk_id, latitude, longitude, recorded_at)
				values (?, 37.5, 127.0, now() - interval '50 minutes'), (?, 37.6, 127.1, now() - interval '40 minutes')
				""", walkId, walkId);
		return walkId;
	}

	// 엽서 생성(외부 그림 생성)을 거치지 않으려고 완성된 엽서 행을 넣는다
	private long postcard(long petId, Long ownerId) {
		return jdbcTemplate.queryForObject("""
				insert into postcards (pet_id, owner_member_id, source_kind, source_id, source_content,
				  source_pet_species, generator, title, text, status, requested_on, created_at, completed_at)
				values (?, ?, 'DIARY', 1, '산책한 날', 'DOG', 'fake', '엽서', '오늘도 신났어', 'COMPLETED',
				  current_date, now(), now())
				returning id
				""", Long.class, petId, ownerId);
	}

	private long report(Long reporter, long postId) {
		return createReport.create(new CreateReportCommand(reporter, "POST", postId, "SPAM", null));
	}

	private String status(long assetId) {
		return jdbcTemplate.queryForObject("select status from media_assets where id = ?", String.class, assetId);
	}

	private List<Map<String, Object>> rows(String sql, long petId) {
		return jdbcTemplate.queryForList(sql, petId);
	}

	private void queueUnlink(String kakaoId) {
		jdbcTemplate.update("""
				insert into social_unlink_retry (provider, provider_user_id, encrypted_token, attempts, created_at)
				values ('KAKAO', ?, null, 1, now())
				""", kakaoId);
	}

	private Member socialMember() {
		return Member.registerSocial("social-" + UUID.randomUUID() + "@example.com",
				"가입" + UUID.randomUUID().toString().substring(0, 6), "0001", Instant.now());
	}

	// 소셜로만 가입한 회원처럼 비밀번호 없이 행만 만든다
	private Long member() {
		return jdbcTemplate.queryForObject(
				"insert into member (email, nickname, tag, role, created_at) values (?, ?, '0001', 'USER', now()) returning id",
				Long.class, "hard-delete-" + UUID.randomUUID() + "@example.com",
				"삭제" + UUID.randomUUID().toString().substring(0, 6));
	}

	// 탈퇴 API와 같은 상태로 만든다: WITHDRAWN, 탈퇴 시각, 세대 1 → 2
	private void withdrawAt(Long memberId, Instant withdrawnAt) {
		jdbcTemplate.update("update member set status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1 "
				+ "where id = ?", Timestamp.from(withdrawnAt), memberId);
	}

	private String statusOf(Long memberId) {
		return jdbcTemplate.queryForObject("select status from member where id = ?", String.class, memberId);
	}

	// 하드 삭제가 회원 행의 배타 잠금을 기다리는 중인지 본다
	private void blockedOnMemberLock() {
		await().atMost(Duration.ofSeconds(8)).until(() -> jdbcTemplate.queryForObject(
				"select count(*) from pg_stat_activity where pid <> pg_backend_pid()"
						+ " and wait_event_type = 'Lock' and lower(query) like '%from member %for %'",
				Long.class) > 0);
	}

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	private long count(String sql, Object id) {
		return jdbcTemplate.queryForObject(sql, Long.class, id);
	}
}
