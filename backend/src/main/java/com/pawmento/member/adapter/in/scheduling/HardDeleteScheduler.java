package com.pawmento.member.adapter.in.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;

// 하루 한 번 새벽 4시(Asia/Seoul)에 마감이 지난 탈퇴 회원을 지운다 (#155-R6, 문서 '가정')
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "pawmento.member.hard-delete.enabled", havingValue = "true", matchIfMissing = true)
class HardDeleteScheduler {

	private static final Logger log = LoggerFactory.getLogger(HardDeleteScheduler.class);

	private final HardDeleteWithdrawnMembersUseCase hardDelete;

	HardDeleteScheduler(HardDeleteWithdrawnMembersUseCase hardDelete) {
		this.hardDelete = hardDelete;
	}

	@Scheduled(cron = "${pawmento.member.hard-delete.cron:0 0 4 * * *}", zone = "Asia/Seoul")
	void run() {
		int deleted = hardDelete.deleteExpired();
		log.info("마감이 지난 탈퇴 회원 {}명을 지웠습니다.", deleted);
	}
}
