package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.member.application.port.out.DeleteLocationUsagePort;
import com.pawmento.member.application.port.out.EraseRevokedDiaryLocationsPort;
import com.pawmento.member.application.port.out.EraseRevokedPhotoLocationsPort;
import com.pawmento.member.application.port.out.EraseRevokedWalksPort;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;
import com.pawmento.member.application.port.out.LocationRevocationJob;
import com.pawmento.member.application.port.out.SaveLocationRevocationPort;
import com.pawmento.member.domain.LocationRevocationStatus;

// 담당 어댑터가 연결되기 전이라 DONE·PENDING·예외를 요청으로 만들 수 없어, 처리기의 완료 판정을 포트를 바꿔 끼워 확인한다 (#846 리뷰)
class ProcessLocationRevocationsServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-07T01:00:00Z");

	@Test
	@DisplayName("#597-S4 처리기는 다이어리·사진·산책이 모두 DONE인 작업만 완료한다. 하나라도 PENDING이거나 예외를 던진 작업은 완료하지 않고, 그 작업의 다른 담당과 확인자료 삭제는 계속 부른다 (#775)")
	void completesOnlyWhenEveryPartIsDone() {
		LoadLocationRevocationPort load = mock(LoadLocationRevocationPort.class);
		SaveLocationRevocationPort save = mock(SaveLocationRevocationPort.class);
		EraseRevokedDiaryLocationsPort diaries = mock(EraseRevokedDiaryLocationsPort.class);
		EraseRevokedPhotoLocationsPort photos = mock(EraseRevokedPhotoLocationsPort.class);
		EraseRevokedWalksPort walks = mock(EraseRevokedWalksPort.class);
		DeleteLocationUsagePort usage = mock(DeleteLocationUsagePort.class);
		// 회원 1은 모두 끝남, 회원 2는 사진이 남음, 회원 3은 다이어리 담당이 예외를 던짐
		when(load.findProcessingAfter(0, 20)).thenReturn(List.of(job(11L, 1L), job(12L, 2L), job(13L, 3L)));
		when(diaries.eraseWrittenBy(eq(1L), any())).thenReturn(LocationErasureProgress.DONE);
		when(diaries.eraseWrittenBy(eq(2L), any())).thenReturn(LocationErasureProgress.DONE);
		when(diaries.eraseWrittenBy(eq(3L), any())).thenThrow(new IllegalStateException("diary down"));
		when(photos.eraseUploadedBy(eq(1L), anyLong(), any())).thenReturn(LocationErasureProgress.DONE);
		when(photos.eraseUploadedBy(eq(2L), anyLong(), any())).thenReturn(LocationErasureProgress.PENDING);
		when(photos.eraseUploadedBy(eq(3L), anyLong(), any())).thenReturn(LocationErasureProgress.DONE);
		when(walks.eraseWrittenBy(anyLong(), any())).thenReturn(LocationErasureProgress.DONE);
		when(load.lockStillProcessing(anyLong(), anyLong())).thenReturn(true);
		ProcessLocationRevocationsService service = new ProcessLocationRevocationsService(load, save, diaries, photos,
				walks, new RevokedLocationUsageEraser(load, usage), Clock.fixed(NOW, ZoneOffset.UTC));

		assertThat(service.processPending()).isEqualTo(1);

		verify(save).complete(11L, NOW);
		verify(save, never()).complete(eq(12L), any());
		verify(save, never()).complete(eq(13L), any());
		// 예외를 던진 담당 뒤의 사진·산책 파기와 확인자료 삭제도 그 실행에서 진행한다 (#846 리뷰)
		verify(photos).eraseUploadedBy(eq(3L), eq(300L), any());
		verify(walks).eraseWrittenBy(eq(3L), any());
		verify(usage).deleteOf(3L);
		verify(usage).deleteOf(2L);
	}

	// 사진 파기 상한은 회원 id × 100으로 두어 작업마다 다른 값이 넘어가는지 보이게 한다
	private static LocationRevocationJob job(Long id, Long memberId) {
		return new LocationRevocationJob(id, memberId, 1, LocationRevocationStatus.PROCESSING, memberId * 100);
	}
}
