-- 캡처한 가격이 보통 가격과 크게 달라 회원의 확인을 기다리는지. 확인하기 전에는 가격 기록에 넣지 않는다.
-- 배포하는 동안 이 컬럼을 모르는 이전 버전 서버도 상품을 담을 수 있게 기본값을 둔다
alter table wishlist_items add column is_price_check_needed boolean not null default false;
-- 처음 담은 가격이 가격 기록에 들어갔는지. false면 담은 날의 기록은 다른 회원의 것이다.
-- 이미 있는 상품과 이전 버전 서버가 담는 상품은 지금처럼 보이도록 true로 둔다
alter table wishlist_items add column is_added_price_recorded boolean not null default true;
