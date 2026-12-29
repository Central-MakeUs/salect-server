package com.salect.product.migration;

import org.flywaydb.core.api.MigrationVersion;
import org.springframework.stereotype.Component;

/** 협업 브랜드 이름과 붙여 쓴 꾸밈말의 규칙이 바뀌어, 이미 있는 상품의 가격 묶음 키를 다시 계산하는 Flyway 마이그레이션(V18). */
@Component
public class PriceGroupKeyColorExceptionMigration extends PriceGroupKeyCalculation {

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("18");
    }

    @Override
    public String getDescription() {
        return "recalculate products price group key for color exceptions";
    }
}
