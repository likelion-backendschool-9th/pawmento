package com.pawmento.member.adapter.in.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.pawmento.member.application.port.in.DeleteExpiredLocationUsageRecordsUseCase;

// 하루 한 번 새벽 4시 10분(Asia/Seoul)에 기록한 날부터 6개월이 지난 위치정보 확인자료를 지운다 (#510-R4).
// 약관 제6조 ②의 보유기간을 넘기지 않도록 기본으로 켠다. 지울 것은 6개월 지난 기록뿐이라 처음 켜도 잃는 것이 없다
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "pawmento.member.location-usage-cleanup.enabled", havingValue = "true",
		matchIfMissing = true)
class LocationUsageCleanupScheduler {

	private static final Logger log = LoggerFactory.getLogger(LocationUsageCleanupScheduler.class);

	private final DeleteExpiredLocationUsageRecordsUseCase deleteExpired;

	LocationUsageCleanupScheduler(DeleteExpiredLocationUsageRecordsUseCase deleteExpired) {
		this.deleteExpired = deleteExpired;
	}

	@Scheduled(cron = "${pawmento.member.location-usage-cleanup.cron:0 10 4 * * *}", zone = "Asia/Seoul")
	void run() {
		try {
			int deleted = deleteExpired.deleteExpired();
			log.info("6개월이 지난 위치정보 확인자료 {}줄을 지웠습니다.", deleted);
		}
		catch (RuntimeException e) {
			// 오늘 실패해도 다음 날 같은 조건으로 다시 지운다
			log.error("위치정보 확인자료 정리 작업이 실패했습니다: {}", e.getClass().getSimpleName(), e);
		}
	}
}
