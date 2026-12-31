package com.salect.purchase.service;

import com.salect.purchase.dto.PurchaseResponse;

/** 구매 기록과, 새로 만들었는지. 답하지 않은 같은 기록이 이미 있어 지금 값으로 바꿨으면 isCreated가 false다. */
public record PurchaseResult(PurchaseResponse purchase, boolean isCreated) {}
