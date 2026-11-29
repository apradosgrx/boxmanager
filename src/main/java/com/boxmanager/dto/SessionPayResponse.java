package com.boxmanager.dto;

import com.boxmanager.model.PayRuleType;

import java.math.BigDecimal;

public record SessionPayResponse(Long sessionId, PayRuleType ruleType, BigDecimal rate, BigDecimal amount) {
}
