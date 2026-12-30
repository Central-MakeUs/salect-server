-- 상품마다 가장 최근에 본 판매가 하나. 누구의 가격인지는 남기지 않는다.
-- 가격 기록에는 날짜만 있어 어느 것이 나중인지 알 수 없으므로 비운 채 시작한다
create table product_prices (
    product_id bigint      primary key references products (id),
    sale_price integer     not null,
    -- 이 가격을 본 시각
    priced_at  timestamptz not null,
    -- 지금 판매가로 바뀐 시각. 같은 가격이 다시 들어오면 그대로다
    changed_at timestamptz not null
);

-- 지금 가격이 어디서 왔는지. CAPTURED는 내 캡처, EDITED는 직접 입력하거나 고친 것, FOLLOWED는 product_prices를 따라간 것이다.
-- 이 컬럼을 모르는 이전 버전 서버도 담을 수 있도록 기본값을 둔다
alter table wishlist_items add column price_source varchar(20) not null default 'CAPTURED';
-- 담았을 때 가격. 확인을 기다리는 가격으로 담았으면 그때 product_prices의 가격이다.
-- 직접 입력해 담았거나, 확인을 기다리는데 product_prices에 가격이 없었거나, 이미 가격이 바뀐 기존 상품은 null이다
alter table wishlist_items add column added_price integer;
-- 지금 가격으로 바뀐 시각. 담은 뒤 바뀌지 않았으면 null이다
alter table wishlist_items add column price_changed_at timestamptz;
-- product_prices를 따라가기 전에 내가 본 판매가와 그 시각. FOLLOWED일 때만 있다. 잘린 이름의 상품을 짝지을 때 쓴다
alter table wishlist_items add column own_price integer;
alter table wishlist_items add column own_priced_at timestamptz;
update wishlist_items set added_price = sale_price where priced_at = added_at and not is_price_check_needed;
