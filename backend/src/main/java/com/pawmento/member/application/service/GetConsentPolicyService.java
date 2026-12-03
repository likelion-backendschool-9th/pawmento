package com.pawmento.member.application.service;

import java.util.Arrays;
import java.util.List;

import org.springframework.stereotype.Service;

import com.pawmento.member.application.port.in.ConsentPolicyResult;
import com.pawmento.member.application.port.in.GetConsentPolicyUseCase;
import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.ConsentPolicy;

@Service
public class GetConsentPolicyService implements GetConsentPolicyUseCase {

	@Override
	public ConsentPolicyResult get() {
		List<ConsentPolicyResult.Item> items = Arrays.stream(ConsentItem.values())
			.map(item -> new ConsentPolicyResult.Item(item.name(), ConsentPolicy.itemVersion(item),
					ConsentPolicy.requiredItems().contains(item)))
			.toList();
		return new ConsentPolicyResult(ConsentPolicy.VERSION, items);
	}

}
