package com.salect.combination.service;

import com.salect.combination.dto.SavedCombinationResponse;

/** 저장한 조합과, 새로 만들었는지. 같은 조합이 이미 있어 값만 바꿨으면 isCreated가 false다. */
public record SavedCombinationResult(SavedCombinationResponse combination, boolean isCreated) {}
