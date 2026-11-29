package com.boxmanager.dto;

import java.math.BigDecimal;

/** {@code applied} is false for a preview and true once the upgrade has been done. */
public record UpgradeQuoteResponse(Long memberId, Long newPlanId, BigDecimal proratedCharge, boolean applied) {
}
