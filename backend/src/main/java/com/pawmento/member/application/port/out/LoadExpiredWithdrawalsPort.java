package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.List;

// 탈퇴 시각이 기준보다 앞선 회원 id. 잠그지 않고 읽는다. 지우기 직전에 한 명씩 잠그고 다시 확인한다 (#155-R6)
public interface LoadExpiredWithdrawalsPort {
	List<Long> loadWithdrawnBefore(Instant cutoff);
}
