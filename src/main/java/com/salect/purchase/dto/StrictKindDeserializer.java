package com.salect.purchase.dto;

import com.salect.combination.domain.SavedCombinationKind;
import com.salect.global.common.json.StrictEnumDeserializer;

/** 조합 종류의 이름만 받는다. */
class StrictKindDeserializer extends StrictEnumDeserializer<SavedCombinationKind> {

    StrictKindDeserializer() {
        super(SavedCombinationKind.class);
    }
}
