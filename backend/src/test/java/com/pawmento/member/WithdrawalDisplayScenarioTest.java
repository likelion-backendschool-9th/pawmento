package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.GetDiaryEntryResult;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetUseCase;
import com.pawmento.question.application.port.in.CreateQuestionAnswerCommand;
import com.pawmento.question.application.port.in.CreateQuestionAnswerUseCase;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptCommand;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptUseCase;
import com.pawmento.question.application.port.in.QuestionAnswerResult;
import com.pawmento.support.SignUpTokens;

// 시나리오는 docs/member/withdrawal.md의 7. 작성자 표시(#155-R7)와 docs/diary/withdrawn-author.md 1장에 있다.
// 탈퇴·복구·하드 삭제는 회원 행만 바꿔 만든다. 그 흐름 자체는 Withdrawal*ScenarioTest와 HardDeleteWithdrawnMembersTest가 확인한다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
		"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.media.worker.enabled=false" })
@AutoConfigureMockMvc
class WithdrawalDisplayScenarioTest {

	private static final String DIARIES = "/api/v1/diaries";
	private static final String ANSWERS = "/api/v1/questions/answers";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private SignUpMemberUseCase signUpMember;

	@Autowired
	private CreatePetUseCase createPet;

	@Autowired
	private SavePetFamilyMemberPort families;

	@Autowired
	private CreateDiaryEntryUseCase createDiary;

	@Autowired
	private EnsureCurrentQuestionPromptUseCase ensurePrompt;

	@Autowired
	private CreateQuestionAnswerUseCase createAnswer;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#155-S24·S25·S26 탈퇴 대기·하드 삭제된 작성자의 다이어리와 질문 답변은 \"탈퇴한 회원입니다\"로 보이고, 복구하면 원래 이름이며, 저장된 이름은 바뀌지 않는다")
	void withdrawnAuthor() throws Exception {
		long owner = member("하루보호자");
		long writer = member("작성가족");
		long pet = createPet.create(new CreatePetCommand(owner, "하루", "DOG", null, null)).petId();
		families.save(PetFamilyMember.join(pet, writer, Instant.now()));
		long written = diary(writer, pet, "탈퇴할 가족의 일기");
		long kept = diary(owner, pet, "남은 회원의 일기");
		long answer = answer(owner, writer, pet);

		// S24 보관 중(10일 지남): 보여 줄 때만 가리고 저장된 이름은 그대로다
		withdrawAt(writer, Instant.now().minus(Duration.ofDays(10)));
		expectAuthor(owner, pet, written, writer, GetDiaryEntryResult.Author.WITHDRAWN_NAME);
		expectAnswerAuthor(owner, pet, answer, writer, QuestionAnswerResult.Author.WITHDRAWN_NAME);
		assertThat(snapshotOf(written)).as("보관 중 다이어리에 저장된 이름").isEqualTo("작성가족");
		assertThat(answerSnapshotOf(answer)).as("보관 중 답변에 저장된 이름").isEqualTo("작성가족");

		// S25 복구: 원래 이름이 다시 보인다
		jdbcTemplate.update("update member set status = 'ACTIVE', withdrawn_at = null where id = ?", writer);
		expectAuthor(owner, pet, written, writer, "작성가족");
		expectAnswerAuthor(owner, pet, answer, writer, "작성가족");

		// S26 하드 삭제: 회원 행이 없으면 확인 포트가 그 작성자를 돌려준다
		jdbcTemplate.update("delete from member where id = ?", writer);
		expectAuthor(owner, pet, written, writer, GetDiaryEntryResult.Author.WITHDRAWN_NAME);
		expectAnswerAuthor(owner, pet, answer, writer, QuestionAnswerResult.Author.WITHDRAWN_NAME);

		// 같은 목록에 있는 다른 작성자의 일기는 원래 이름이다
		mockMvc.perform(get(DIARIES + "?petId=" + pet).with(loginAs(owner)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[?(@.diaryId == " + kept + ")].author.displayName").value(contains("하루보호자")));
	}

	// 상세와 목록이 같은 작성자 표시를 준다. 작성자 id는 탈퇴해도 그대로다.
	// 다이어리 API는 원본 쿼리 문자열(getQueryString)을 직접 읽으므로 param()이 아니라 주소에 petId를 붙인다
	private void expectAuthor(long viewer, long pet, long diaryId, long authorId, String name) throws Exception {
		mockMvc.perform(get(DIARIES + "/" + diaryId + "?petId=" + pet).with(loginAs(viewer)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.author.memberId").value(authorId))
			.andExpect(jsonPath("$.author.displayName").value(name));
		mockMvc.perform(get(DIARIES + "?petId=" + pet).with(loginAs(viewer)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[?(@.diaryId == " + diaryId + ")].author.displayName").value(contains(name)));
	}

	// 답변 상세와 아이의 답변 목록이 같은 작성자 표시를 준다. 질문 API도 원본 쿼리 문자열을 읽어 주소에 petId를 붙인다
	private void expectAnswerAuthor(long viewer, long pet, long answerId, long authorId, String name)
			throws Exception {
		mockMvc.perform(get(ANSWERS + "/" + answerId + "?petId=" + pet).with(loginAs(viewer)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.author.memberId").value(authorId))
			.andExpect(jsonPath("$.author.displayName").value(name));
		mockMvc.perform(get(ANSWERS + "?petId=" + pet).with(loginAs(viewer)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[?(@.answerId == " + answerId + ")].author.displayName").value(contains(name)));
	}

	private RequestPostProcessor loginAs(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)).claim("role", "USER"));
	}

	private long member(String nickname) {
		return signUpMember
			.signUp(signUpTokens.command("display-" + UUID.randomUUID() + "@example.com", "Password123!", nickname))
			.id();
	}

	private long diary(long writer, long pet, String title) {
		return createDiary
			.create(new CreateDiaryEntryCommand(writer, pet, "본문", LocalDate.of(2026, 12, 1), title))
			.diaryId();
	}

	// 소유주가 이번 질문을 받고, 가족이 거기에 답한다
	private long answer(long owner, long writer, long pet) {
		Long promptId = ensurePrompt.ensure(new EnsureCurrentQuestionPromptCommand(owner, pet))
			.current()
			.prompt()
			.promptId();
		return createAnswer.create(new CreateQuestionAnswerCommand(writer, pet, promptId, "공을 쫓으며 뛰었어요"))
			.answer()
			.answerId();
	}

	// 탈퇴 API와 같은 상태로 만든다: WITHDRAWN, 탈퇴 시각, 세대 1 → 2
	private void withdrawAt(long memberId, Instant withdrawnAt) {
		jdbcTemplate.update("update member set status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1 "
				+ "where id = ?", Timestamp.from(withdrawnAt), memberId);
	}

	private String snapshotOf(long diaryId) {
		return jdbcTemplate.queryForObject("select author_name_snapshot from diary_entries where id = ?", String.class,
				diaryId);
	}

	private String answerSnapshotOf(long answerId) {
		return jdbcTemplate.queryForObject("select author_name_snapshot from question_answer where id = ?",
				String.class, answerId);
	}
}
