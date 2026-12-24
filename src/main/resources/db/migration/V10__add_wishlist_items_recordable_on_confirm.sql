-- 지금 가격을 회원이 맞다고 확인하면 가격 기록에 넣어도 되는지. 담을 때 정하고, 오래됐거나 찍은 날짜를 모르거나 편집한 캡처면 false다.
-- 이미 확인을 기다리는 상품과 이 컬럼을 모르는 이전 버전 서버가 담는 상품은 지금처럼 기록되도록 true로 둔다
alter table wishlist_items add column is_recordable_on_confirm boolean not null default true;
