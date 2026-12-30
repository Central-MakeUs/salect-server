package com.salect.support;

import com.salect.TestcontainersConfiguration;
import com.salect.global.config.JpaConfig;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 서비스를 실제 PostgreSQL에 붙여 확인하는 테스트. 커밋·롤백과 동시 요청이 실제와 같도록 테스트 트랜잭션을 끄고, 대신 매번 테이블을 비운다. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({TestcontainersConfiguration.class, JpaConfig.class, MutableClock.class})
@Sql(
        statements =
                "truncate users, signup_tickets, social_unlink_tasks, products,"
                        + " category_rules"
                        + " restart identity cascade")
public @interface ServiceDbTest {}
