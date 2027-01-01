package com.salect.user.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 회원. 로그인 수단은 따로 연결하므로 여기에는 두지 않는다. */
@Entity
@Table(name = "users")
@Getter
public class User extends BaseTimeEntity {

    public static final int MAX_MUSINSA_GRADE = 9;
    public static final int MAX_BUDGET = 100_000_000;
    public static final int MAX_NAME_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 앱이 보낸 표시용 이름. 받지 못했으면 null이다. 확인된 값이 아니므로 본인 확인이나 권한 판단에 쓰지 않는다. */
    @Column(length = MAX_NAME_LENGTH)
    private String name;

    /** 심사용 데모 회원인지. 한 명뿐이고, 담은 가격을 공용 가격 기록에 넣지 않는다. */
    @Column(nullable = false)
    private boolean isDemo;

    /** 무신사 등급. 선택하지 않았으면 null이다. */
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private Integer musinsaGrade;

    /** 예산(원). 정하지 않았으면 null이다. */
    private Integer budget;

    /** 예산을 마지막으로 바꾼 시각. 예산이 없거나 언제 바꿨는지 모르는 옛 예산이면 null이다. */
    private Instant budgetUpdatedAt;

    @Column(nullable = false)
    private boolean isRecombinationNotificationEnabled = true;

    @Column(nullable = false)
    private boolean isCouponDeadlineNotificationEnabled = true;

    /** 혜택 알림(광고) 수신에 동의했는지. */
    @Column(nullable = false)
    private boolean isBenefitNotificationAgreed;

    /** 혜택 알림에 마지막으로 동의하거나 철회한 시각. 바꾼 적이 없으면 null이다. */
    private Instant benefitNotificationChangedAt;

    /** 이름을 받지 못했으면 name은 null이다. */
    public static User named(String name) {
        User user = new User();
        user.name = name;
        return user;
    }

    public static User demo() {
        User user = new User();
        user.isDemo = true;
        return user;
    }

    /** null이면 선택하지 않은 상태로 되돌린다. */
    public void changeMusinsaGrade(Integer musinsaGrade) {
        this.musinsaGrade = musinsaGrade;
    }

    public void changeNotificationSettings(boolean recombination, boolean couponDeadline) {
        this.isRecombinationNotificationEnabled = recombination;
        this.isCouponDeadlineNotificationEnabled = couponDeadline;
    }

    /** 지금 동의 상태와 같으면 바꾼 시각도 그대로 둔다. */
    public void changeBenefitNotification(boolean agreed, Instant now) {
        if (this.isBenefitNotificationAgreed == agreed) {
            return;
        }
        this.isBenefitNotificationAgreed = agreed;
        this.benefitNotificationChangedAt = now;
    }

    /** 지금 예산과 같으면 바꾼 시각도 그대로 둔다. */
    public void changeBudget(int budget, Instant now) {
        if (this.budget != null && this.budget == budget) {
            return;
        }
        this.budget = budget;
        this.budgetUpdatedAt = now;
    }

    /** 예산을 정하기 전 상태로 되돌린다. */
    public void endBudget() {
        this.budget = null;
        this.budgetUpdatedAt = null;
    }
}
