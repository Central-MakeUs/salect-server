-- 잘린 이름에 맞는 상품을 같은 브랜드에서 찾는다.
-- 담기는 products를 먼저 쓰므로, 배포 중 서로 기다리지 않게 이 인덱스부터 만든다
create index idx_products_brand on products (brand);

-- 끝이 "..."으로 잘린 이름으로 담았을 때의 그 이름. 나중에 전체 이름의 상품으로 이어져도 남겨 두어 다시 캡처한 것을 알아본다.
-- 이 컬럼을 모르는 이전 버전 서버가 담는 상품은 null이다
alter table wishlist_items add column truncated_name varchar(200);

-- 잘린 이름만으로는 다른 상품인지 알 수 없어 같은 상품 행을 여러 번 담을 수 있다. 전체 이름으로 담은 상품만 하나로 막는다
alter table wishlist_items drop constraint uk_wishlist_items_user_product;
create unique index uk_wishlist_items_user_product
    on wishlist_items (user_id, product_id) where truncated_name is null;

-- 위의 유니크 인덱스에 모든 행이 들어 있지 않아, 회원의 목록을 읽을 인덱스를 따로 둔다
create index idx_wishlist_items_user_id on wishlist_items (user_id);
