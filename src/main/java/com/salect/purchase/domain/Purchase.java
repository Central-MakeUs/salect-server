package com.salect.purchase.domain;

import com.salect.combination.domain.SavedCombinationKind;
import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원이 구매하러 간 조합과, 조합대로 샀는지에 대한 답. 저장한 조합과 달리 금액과 상품을 그때 값으로 남긴다. */
@Entity
@Table(name = "purchases")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Purchase extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SavedCombinationKind kind;

    /** 구매하러 갈 때의 예산(원). 정하지 않았으면 null이다. */
    private Integer budget;

    @Column(nullable = false)
    private long paymentAmount;

    @Column(nullable = false)
    private long savedAmount;

    /** 마지막으로 구매하러 간 시각. */
    @Column(nullable = false)
    private Instant wentAt;

    @Enumerated(EnumType.STRING)
    private PurchaseAnswer answer;

    /** 처음 답한 시각. 답을 바꿔도 그대로다. */
    private Instant answeredAt;

    /** 샀는지 묻는 팝업을 띄우지 않을지. 답과는 관계없다. */
    @Column(nullable = false)
    private boolean isPromptHidden;

    @OneToMany(mappedBy = "purchase", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PurchaseItem> items = new ArrayList<>();

    public Purchase(
            Long userId,
            SavedCombinationKind kind,
            Integer budget,
            long paymentAmount,
            long savedAmount,
            List<PlannedItem> plannedItems,
            Instant wentAt) {
        this.userId = userId;
        this.kind = kind;
        changePlan(budget, paymentAmount, savedAmount, wentAt);
        plannedItems.forEach(planned -> items.add(new PurchaseItem(this, planned)));
    }

    /**
     * 같은 상품으로 다시 구매하러 갔다. 그때 값을 지금 값으로 바꾸고 다시 묻는다.
     *
     * @param plannedItems 지금 items와 상품이 같다. 순서는 달라도 된다
     */
    public void goAgain(
            Integer budget,
            long paymentAmount,
            long savedAmount,
            List<PlannedItem> plannedItems,
            Instant wentAt) {
        changePlan(budget, paymentAmount, savedAmount, wentAt);
        // 행을 지우고 다시 넣지 않고 앞에서부터 덮어써, 바뀐 상품만 저장한다
        for (int i = 0; i < plannedItems.size(); i++) {
            items.get(i).change(plannedItems.get(i));
        }
        isPromptHidden = false;
    }

    public boolean isAnswered() {
        return answer != null;
    }

    /** 이미 답했으면 답만 바꾼다. */
    public void answer(PurchaseAnswer answer, Instant now) {
        if (!isAnswered()) {
            answeredAt = now;
        }
        this.answer = answer;
    }

    public void hidePrompt() {
        isPromptHidden = true;
    }

    private void changePlan(Integer budget, long paymentAmount, long savedAmount, Instant wentAt) {
        this.budget = budget;
        this.paymentAmount = paymentAmount;
        this.savedAmount = savedAmount;
        this.wentAt = wentAt;
    }
}
