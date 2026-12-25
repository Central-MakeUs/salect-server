-- 이름을 받지 못한 회원은 null이다. 이 컬럼을 모르는 이전 버전 서버도 그대로 회원을 만들 수 있다
alter table users
    add column name varchar(100) check (name <> '');
