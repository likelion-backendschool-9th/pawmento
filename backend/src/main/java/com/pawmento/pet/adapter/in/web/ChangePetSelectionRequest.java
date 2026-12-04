package com.pawmento.pet.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public record ChangePetSelectionRequest(@NotNull @Positive Long petId, @NotNull @PositiveOrZero Long version) {}
