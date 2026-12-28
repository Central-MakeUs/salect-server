package com.salect.product.migration;

import org.flywaydb.core.api.MigrationVersion;
import org.springframework.stereotype.Component;

/** 색 규칙이 바뀌고 잘린 이름의 키를 비우게 되어, 이미 있는 상품의 가격 묶음 키를 다시 계산하는 Flyway 마이그레이션(V16). */
@Component
public class PriceGroupKeyColorRuleMigration extends PriceGroupKeyCalculation {

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("16");
    }

    @Override
    public String getDescription() {
        return "recalculate products price group key";
    }
}
