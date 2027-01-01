package com.salect.product.migration;

import org.flywaydb.core.api.MigrationVersion;
import org.springframework.stereotype.Component;

/** 앞말에 붙은 차콜 계열도 색으로 보게 되어, 이미 있는 상품의 가격 묶음 키를 다시 계산하는 Flyway 마이그레이션(V27). */
@Component
public class PriceGroupKeyCharcoalMigration extends PriceGroupKeyCalculation {

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("27");
    }

    @Override
    public String getDescription() {
        return "recalculate products price group key for attached charcoal";
    }
}
