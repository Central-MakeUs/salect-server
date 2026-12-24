package com.salect.user.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

/** 회원. 로그인 수단은 따로 연결하므로 여기에는 두지 않는다. */
@Entity
@Table(name = "users")
@Getter
public class User extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 심사용 데모 회원인지. 한 명뿐이고, 담은 가격을 공용 가격 기록에 넣지 않는다. */
    @Column(nullable = false)
    private boolean isDemo;

    public static User demo() {
        User user = new User();
        user.isDemo = true;
        return user;
    }
}
