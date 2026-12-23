-- 값이 같은 상품끼리 가격 기록을 함께 쓴다. null이면 그 상품의 기록만 쓴다.
-- 이미 있는 상품의 값은 V5(PriceGroupKeyMigration)가 채운다
alter table products add column price_group_key varchar(500);
create index idx_products_price_group_key on products (price_group_key);
