package com.salect.auth.service;

import java.util.function.IntUnaryOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** 많은 행을 짧은 트랜잭션 여러 개로 나눠 지운다. */
@Component
@RequiredArgsConstructor
class BatchDeleter {

    private static final int BATCH_SIZE = 500;

    private final TransactionTemplate transactionTemplate;

    /** deleteBatch는 최대 행 수를 받아 그만큼만 지우고 지운 수를 돌려준다. 최대보다 적게 지우면 더 없는 것으로 보고 끝낸다. */
    int deleteAll(IntUnaryOperator deleteBatch) {
        int total = 0;
        int deleted;
        do {
            deleted = transactionTemplate.execute(status -> deleteBatch.applyAsInt(BATCH_SIZE));
            total += deleted;
        } while (deleted == BATCH_SIZE);
        return total;
    }
}
