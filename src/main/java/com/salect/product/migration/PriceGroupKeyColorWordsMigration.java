package com.salect.product.migration;

import org.flywaydb.core.api.MigrationVersion;
import org.springframework.stereotype.Component;

/** 색 단어가 늘어, 이미 있는 상품의 가격 묶음 키를 다시 계산하는 Flyway 마이그레이션(V17). */
@Component
public class PriceGroupKeyColorWordsMigration extends PriceGroupKeyCalculation {

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("17");
    }

    @Override
    public String getDescription() {
        return "recalculate products price group key for new colors";
    }
}
