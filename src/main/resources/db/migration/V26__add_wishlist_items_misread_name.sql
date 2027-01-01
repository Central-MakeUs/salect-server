-- 처음 담을 때 잘못 읽힌 색 단어를 고쳤으면, 고치기 전 이름. 고치지 않았거나 이 컬럼이 생기기 전에 담았으면 null이다
alter table wishlist_items add column misread_name varchar(200);
