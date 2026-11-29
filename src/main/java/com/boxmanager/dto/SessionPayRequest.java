package com.boxmanager.dto;

import com.boxmanager.model.PayRuleType;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record SessionPayRequest(@NotNull PayRuleType ruleType, @NotNull BigDecimal rate, @NotNull Long sessionId) {
}
