package com.pawmento.pet.adapter.in.web.exception;

import com.pawmento.global.exception.RuleViolationException;

public class InvalidPetBirthRequestException extends RuleViolationException {

	public InvalidPetBirthRequestException(String message) {
		super(message);
	}
}
