package com.salect.product.migration;

import org.flywaydb.core.api.MigrationVersion;
import org.springframework.stereotype.Component;

/** V4에서 추가한 가격 묶음 키를 이미 있는 상품에 채우는 Flyway 마이그레이션(V5). */
@Component
public class PriceGroupKeyMigration extends PriceGroupKeyCalculation {

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("5");
    }

    @Override
    public String getDescription() {
        return "fill products price group key";
    }
}
