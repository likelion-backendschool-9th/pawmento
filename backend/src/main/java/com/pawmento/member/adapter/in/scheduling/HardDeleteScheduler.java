package com.pawmento.member.adapter.in.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;

// 하루 한 번 새벽 4시(Asia/Seoul)에 마감이 지난 탈퇴 회원을 지운다 (#155-R6, 문서 '가정').
// 연결 끊기·반려동물 정리·질문 답변 이름 바꾸기가 모두 들어오기 전에는 지우면 되돌릴 수 없는 정보가 사라지므로
// 기본으로 꺼 두고, 마지막 단계에서 pawmento.member.hard-delete.enabled=true로 켠다
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "pawmento.member.hard-delete.enabled", havingValue = "true", matchIfMissing = false)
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
