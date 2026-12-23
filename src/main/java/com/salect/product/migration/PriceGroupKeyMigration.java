package com.salect.product.migration;

import com.salect.product.domain.PriceGroupKey;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.stereotype.Component;

/** V4에서 추가한 가격 묶음 키를 이미 있는 상품에 채우는 Flyway 마이그레이션(V5). 색을 빼는 규칙이 자바에 있어 SQL로 쓰지 않는다. */
@Component
public class PriceGroupKeyMigration implements JavaMigration {

    private static final int BATCH_SIZE = 1_000;

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("5");
    }

    @Override
    public String getDescription() {
        return "fill products price group key";
    }

    @Override
    public Integer getChecksum() {
        return null;
    }

    @Override
    public boolean canExecuteInTransaction() {
        return true;
    }

    @Override
    public void migrate(Context context) throws SQLException {
        Connection connection = context.getConnection();
        try (PreparedStatement select =
                        connection.prepareStatement(
                                "select id, brand, name from products where id > ?"
                                        + " order by id limit "
                                        + BATCH_SIZE);
                PreparedStatement update =
                        connection.prepareStatement(
                                "update products set price_group_key = ?"
                                        + " where id = ? and price_group_key is distinct from ?")) {
            long lastId = 0;
            int count = BATCH_SIZE;
            while (count == BATCH_SIZE) {
                select.setLong(1, lastId);
                count = 0;
                try (ResultSet products = select.executeQuery()) {
                    while (products.next()) {
                        lastId = products.getLong("id");
                        String key =
                                PriceGroupKey.of(
                                        products.getString("brand"), products.getString("name"));
                        update.setString(1, key);
                        update.setLong(2, lastId);
                        update.setString(3, key);
                        update.addBatch();
                        count++;
                    }
                }
                update.executeBatch();
            }
        }
    }
}
