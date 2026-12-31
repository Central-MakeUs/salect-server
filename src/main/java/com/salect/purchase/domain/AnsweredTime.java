package com.salect.purchase.domain;

import java.time.Instant;
import java.util.List;

/** 답한 기록의 구매하러 간 시각과 처음 답한 시각. */
public record AnsweredTime(Instant wentAt, Instant answeredAt) {

    /**
     * 이때 구매하러 간 기록의 예산이 다른 기록의 답으로 이미 끝났는지. 간 시각과 같은 때에 끝났어도 끝난 것으로 본다. 늦은 답은 예산을 끝내지 않았으므로 세지 않는다.
     * 세면 그 사이 새 예산으로 간 기록에 답해도 예산이 끝나지 않는다.
     *
     * @param answered 회원이 답한 기록 전체. 처음 답한 순서다
     */
    public static boolean isBudgetEndedSince(Instant wentAt, List<AnsweredTime> answered) {
        Instant endedAt = null;
        for (AnsweredTime time : answered) {
            if (endedAt == null || endedAt.isBefore(time.wentAt)) {
                endedAt = time.answeredAt;
            }
        }
        return endedAt != null && !endedAt.isBefore(wentAt);
    }
}
