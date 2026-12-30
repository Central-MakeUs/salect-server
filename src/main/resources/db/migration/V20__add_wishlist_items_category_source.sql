-- 분류가 어디서 왔는지. CAPTURED는 앱이 읽은 것, GUESSED는 서버가 채운 것(ETC 포함), EDITED는 회원이 바꾼 것이다.
-- 이 컬럼을 모르는 이전 버전 서버가 담는 상품은, 다음 캡처가 고칠 수 있고 다른 회원의 분류를 채우는 데 쓰지 않도록 GUESSED로 둔다
alter table wishlist_items add column category_source varchar(20) not null default 'GUESSED';
update wishlist_items set category_source = 'CAPTURED' where category <> 'ETC';
