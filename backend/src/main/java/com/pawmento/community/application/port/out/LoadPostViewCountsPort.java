package com.pawmento.community.application.port.out;

import java.util.Collection;
import java.util.Map;

public interface LoadPostViewCountsPort {

	Map<Long, Long> loadByPostIds(Collection<Long> postIds);

}
