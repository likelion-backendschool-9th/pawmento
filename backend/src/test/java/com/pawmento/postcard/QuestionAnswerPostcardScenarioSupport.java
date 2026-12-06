package com.pawmento.postcard;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

import com.pawmento.question.application.port.in.CreateQuestionAnswerCommand;
import com.pawmento.question.application.port.in.CreateQuestionAnswerUseCase;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptCommand;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptUseCase;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;

abstract class QuestionAnswerPostcardScenarioSupport extends PostcardScenarioSupport {
  static final String QUESTION = "오늘 가장 좋아한 장소는?";
  static final String ANSWER = "공원 벤치 옆 낙엽 더미";

  @Autowired EnsureCurrentQuestionPromptUseCase prompts;
  @Autowired CreateQuestionAnswerUseCase answers;

  long answerAsset(long owner, long pet, boolean audio) {
    long id = asset(owner, pet, audio);
    jdbc.update("update media_assets set purpose='QUESTION_ANSWER_ATTACHMENT' where id=?", id);
    return id;
  }

  long answer(long owner, long pet, Long... attachments) {
    jdbc.update(
        "insert into member(id,email,nickname,tag,role,created_at) values(?,?,?,?,'USER',now())",
        owner, "answer-" + owner + "@test.example", "엽서 가족", String.format("%04d", owner % 10000));
    long prompt = prompts.ensure(new EnsureCurrentQuestionPromptCommand(owner, pet))
        .current().prompt().promptId();
    jdbc.update("update question_prompt set question_snapshot=? where id=?", QUESTION, prompt);
    doAnswer(i -> new ByteArrayInputStream(
        (i.getArgument(1) + ":" + i.getArgument(0)).getBytes(StandardCharsets.UTF_8)))
        .when(mediaFiles).open(anyString(), anyString());
    return answers.create(new CreateQuestionAnswerCommand(owner, pet, prompt, ANSWER, List.of(attachments)))
        .answer().answerId();
  }

  static String answerSource(long id) {
    return "{\"source\":{\"kind\":\"QUESTION_ANSWER\",\"id\":"
        + id
        + "},\"consent\":true,\"adultConfirmed\":true}";
  }
}
