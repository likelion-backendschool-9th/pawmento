package com.pawmento.member.adapter.in.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.pawmento.member.application.port.in.ProcessLocationRevocationsUseCase;

import lombok.RequiredArgsConstructor;

// 10분마다 위치 동의 전체 철회 작업을 처리한다 (#775).
// 다이어리·사진·산책 파기가 모두 연결되기 전에는 작업이 끝나지 않으므로 기본으로 꺼 두고,
// 연결과 QA를 마친 뒤 pawmento.member.location-revocation.enabled=true로 켠다 (#597 개발 순서 4·5)
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "pawmento.member.location-revocation.enabled", havingValue = "true",
		matchIfMissing = false)
@RequiredArgsConstructor
class LocationRevocationScheduler {

	private static final Logger log = LoggerFactory.getLogger(LocationRevocationScheduler.class);

	private final ProcessLocationRevocationsUseCase processLocationRevocations;

	@Scheduled(cron = "${pawmento.member.location-revocation.cron:0 */10 * * * *}", zone = "Asia/Seoul")
	void run() {
		try {
			int completed = processLocationRevocations.processPending();
			if (completed > 0) {
				log.info("위치 동의 전체 철회 작업 {}개를 마쳤습니다.", completed);
			}
		}
		catch (RuntimeException e) {
			// 작업마다 실패를 따로 처리하므로 여기까지 오는 것은 작업 목록을 읽지 못한 경우다. 다음 실행에서 다시 돈다
			log.error("위치 동의 전체 철회 처리가 실패했습니다: {}", e.getClass().getSimpleName(), e);
		}
	}
}
