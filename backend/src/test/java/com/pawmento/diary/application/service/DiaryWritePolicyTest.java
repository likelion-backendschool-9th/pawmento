package com.pawmento.diary.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.pawmento.diary.application.exception.DiaryFeatureUnavailableException;
import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import java.time.*;
import org.junit.jupiter.api.*;

class DiaryWritePolicyTest {
  private final CheckDiaryPetAccessPort access = mock(CheckDiaryPetAccessPort.class);
  private final SaveDiaryEntryPort save = mock(SaveDiaryEntryPort.class);
  private final LoadDiaryEntryPort load = mock(LoadDiaryEntryPort.class);
  private final Clock clock = Clock.fixed(Instant.parse("2026-11-17T15:00:00Z"), ZoneOffset.UTC);
  private final DiaryWriteFeatures[] unsupported = {
    new DiaryWriteFeatures(null, true),
    new DiaryWriteFeatures(java.util.List.of(1L), true),
    new DiaryWriteFeatures(null, DiaryLocationChange.auto())
  };

  @Test
  @DisplayName("#32-S23 웹을 거치지 않은 생성·수정도 미지원 위치를 거부하고 저장하지 않는다")
  void writePolicy() {
    var creator =
        new CreateDiaryEntryTransaction(
            access,
            mock(LoadDiaryAuthorNamePort.class),
            mock(DiaryAttachmentsPort.class),
            mock(DiaryMediaPort.class),
            mock(DiaryResults.class),
            mock(DiaryLocationSharing.class),
            save,
            clock,
            mock(DiaryLocationManager.class),
            mock(RecordDiaryLocationUsagePort.class),
            mock(DiaryLocationWriteAuthorization.class));
    var editor =
        new EditDiaryEntryTransaction(
            access,
            mock(DiaryAttachmentsPort.class),
            mock(DiaryMediaPort.class),
            mock(DiaryResults.class),
            mock(DiaryLocationSharing.class),
            load,
            save,
            clock,
            mock(DiaryLocationManager.class),
            mock(RecordDiaryLocationUsagePort.class),
            mock(DiaryLocationWriteAuthorization.class));
    for (var features : unsupported) {
      assertThatThrownBy(
              () ->
                  creator.create(
                      new CreateDiaryEntryCommand(
                          1L, 2L, "일기", LocalDate.of(2026, 11, 17), features, "테스트 일기"),
                      null))
          .as("생성 기능=%s", features)
          .isInstanceOf(DiaryFeatureUnavailableException.class);
      assertThatThrownBy(
              () ->
                  editor.edit(new EditDiaryEntryCommand(1L, 2L, 3L, "일기", null, 0L, features), null))
          .as("수정 기능=%s", features)
          .isInstanceOf(DiaryFeatureUnavailableException.class);
    }
    verifyNoInteractions(save);
  }
}
