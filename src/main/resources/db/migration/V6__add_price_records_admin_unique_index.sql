-- 운영진이 등록한 가격은 상품·날짜마다 하나만 둔다. 다시 등록하면 이 인덱스로 찾아 새 값으로 바꾼다
create unique index uk_price_records_admin_product_day
    on price_records (product_id, captured_on) where source = 'ADMIN';
