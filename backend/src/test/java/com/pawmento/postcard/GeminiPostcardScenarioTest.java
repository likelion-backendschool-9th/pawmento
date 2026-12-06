package com.pawmento.postcard;

import static org.assertj.core.api.Assertions.assertThat;

import com.pawmento.postcard.adapter.out.ai.GeminiPostcardImageAdapter;
import com.pawmento.postcard.application.port.out.GeneratePostcardImagePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@TestPropertySource(properties = {
  "pawmento.postcard.generator=gemini",
  "pawmento.postcard.gemini.api-key=test-key"
})
class GeminiPostcardScenarioTest extends PostcardScenarioSupport {
  @Autowired ApplicationContext context;

  private MockRestServiceServer gemini;

  @BeforeEach
  void bindGeminiServer() {
    var builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com");
    gemini = MockRestServiceServer.bindTo(builder).build();
    // 실제 설정으로 등록된 어댑터를 쓰면서 HTTP 전송만 가짜 서버로 바꾼다.
    ReflectionTestUtils.setField(generator, "restClient", builder.build());
  }

  @Test
  @DisplayName("#797-S2 Gemini 생성기만 등록하고 엽서 요청에 생성기 이름을 저장한다")
  void selectsAndStoresGemini() throws Exception {
    assertThat(context.getBeansOfType(GeneratePostcardImagePort.class).values())
        .singleElement().isInstanceOf(GeminiPostcardImageAdapter.class);
    assertThat(generator.name()).isEqualTo("gemini");

    long owner = member(), pet = pet(owner, "GARDEN");
    long diary = diary(owner, pet, "산책");
    long id = postcard(owner, pet, diarySource(diary));

    assertThat(jdbc.queryForObject("select generator from postcards where id=?", String.class, id))
        .isEqualTo("gemini");
  }

  @Test
  @DisplayName("#797-S4 [외부] Cloudflare로 접수한 엽서는 Gemini에 보내지 않고 실패 처리해 회원 사용 횟수를 돌려준다")
  void rejectsPendingCloudflarePostcardWithoutCallingGemini() throws Exception {
    long owner = member(), pet = pet(owner, "GARDEN");
    long diary = diary(owner, pet, "산책");
    long id = postcard(owner, pet, diarySource(diary));
    jdbc.update("update postcards set generator='cloudflare' where id=?", id);
    assertThat(stateOf(id)).isEqualTo("PROCESSING");
    assertThat(used(owner)).isEqualTo(1);

    assertThat(worker.processNext()).isTrue();

    gemini.verify();
    assertThat(stateOf(id)).isEqualTo("FAILED");
    assertThat(used(owner)).isZero();
  }
}
