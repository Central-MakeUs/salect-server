package com.salect.purchase.dto;

import java.util.List;

/** 아직 답하지 않은 구매 기록. */
public record PurchasesResponse(List<PurchaseResponse> purchases) {}
