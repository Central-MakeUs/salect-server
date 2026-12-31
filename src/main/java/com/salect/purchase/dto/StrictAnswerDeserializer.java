package com.salect.purchase.dto;

import com.salect.global.common.json.StrictEnumDeserializer;
import com.salect.purchase.domain.PurchaseAnswer;

/** 답의 이름만 받는다. */
class StrictAnswerDeserializer extends StrictEnumDeserializer<PurchaseAnswer> {

    StrictAnswerDeserializer() {
        super(PurchaseAnswer.class);
    }
}
