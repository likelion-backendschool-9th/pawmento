package com.pawmento.report.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.report.application.exception.ReportSnapshotChangedException;
import com.pawmento.report.application.port.in.CreateReportCommand;
import com.pawmento.report.application.port.out.CheckReporterSuspensionPort;
import com.pawmento.report.application.port.out.HoldReportTargetAuthorPort;
import com.pawmento.report.application.port.out.LoadLatestReportPort;
import com.pawmento.report.application.port.out.LoadReportTargetPort;
import com.pawmento.report.application.port.out.LockReportSnapshotMediaPort;
import com.pawmento.report.application.port.out.SaveReportPort;
import com.pawmento.report.domain.ReportTarget;
import com.pawmento.report.domain.TargetType;

class CreateReportServiceTest {

	@Test
	@DisplayName("#556 글 이미지가 계속 바뀌어 다시 읽기 한도를 넘으면 409 예외가 발생한다")
	void rejectsWhenSnapshotKeepsChanging() {
		var targets = mock(LoadReportTargetPort.class);
		when(targets.load(TargetType.POST, 7L)).thenReturn(targetWithImage(11L))
			.thenReturn(targetWithImage(12L))
			.thenReturn(targetWithImage(13L))
			.thenReturn(targetWithImage(14L));
		var service = new CreateReportService(targets, mock(HoldReportTargetAuthorPort.class),
			mock(LockReportSnapshotMediaPort.class),
			mock(LoadLatestReportPort.class), mock(SaveReportPort.class), mock(CheckReporterSuspensionPort.class),
			Clock.systemUTC());

		assertThatThrownBy(() -> service.create(new CreateReportCommand(1L, "POST", 7L, "SPAM", null)))
			.isInstanceOf(ReportSnapshotChangedException.class);
	}

	private static Optional<ReportTarget> targetWithImage(long assetId) {
		return Optional.of(new ReportTarget(TargetType.POST, 7L, 2L, 1L, "산책 후기", "공원 한 바퀴", "LIFE",
			List.of(assetId)));
	}

}
