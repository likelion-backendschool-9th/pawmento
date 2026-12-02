package com.pawmento.member.adapter.in.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.in.UnlinkSocialAccountsUseCase;

// 하루 한 번 새벽 4시(Asia/Seoul)에 마감이 지난 탈퇴 회원을 지운다 (#155-R6, 문서 '가정').
// 연결 끊기·반려동물 정리·질문 답변 이름 바꾸기가 모두 들어오기 전에는 지우면 되돌릴 수 없는 정보가 사라지므로
// 기본으로 꺼 두고, 마지막 단계에서 pawmento.member.hard-delete.enabled=true로 켠다
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "pawmento.member.hard-delete.enabled", havingValue = "true", matchIfMissing = false)
class HardDeleteScheduler {

	private static final Logger log = LoggerFactory.getLogger(HardDeleteScheduler.class);

	private final HardDeleteWithdrawnMembersUseCase hardDelete;

	private final UnlinkSocialAccountsUseCase unlinkSocialAccounts;

	HardDeleteScheduler(HardDeleteWithdrawnMembersUseCase hardDelete, UnlinkSocialAccountsUseCase unlinkSocialAccounts) {
		this.hardDelete = hardDelete;
		this.unlinkSocialAccounts = unlinkSocialAccounts;
	}

	@Scheduled(cron = "${pawmento.member.hard-delete.cron:0 0 4 * * *}", zone = "Asia/Seoul")
	void run() {
		try {
			int deleted = hardDelete.deleteExpired();
			log.info("마감이 지난 탈퇴 회원 {}명을 지웠습니다.", deleted);
		}
		catch (RuntimeException e) {
			// 삭제가 실패해도 예전에 실패해 남은 연결 끊기는 이어서 한다
			log.error("탈퇴 회원 하드 삭제 작업이 실패했습니다: {}", e.getClass().getSimpleName(), e);
		}
		// 삭제를 커밋한 뒤에 부른다. 오늘 지운 회원과 예전에 실패한 계정의 제공자 연결을 끊는다 (#155-S14, #155-S16)
		int unlinked = unlinkSocialAccounts.unlinkPending();
		log.info("하드 삭제한 소셜 계정 {}개의 제공자 연결을 끊었습니다.", unlinked);
	}
}
