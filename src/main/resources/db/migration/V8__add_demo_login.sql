-- 심사용 데모 회원. 이 컬럼을 모르는 이전 버전 서버도 회원을 만들 수 있게 기본값을 둔다
alter table users add column is_demo boolean not null default false;
-- 데모 회원은 하나만 둔다
create unique index uk_users_demo on users (is_demo) where is_demo;

-- 데모 로그인에서 비밀번호를 연속으로 틀린 횟수와 잠금. 이 한 행을 잠가 데모 로그인을 차례로 처리한다
create table demo_login_lock (
    id           smallint primary key check (id = 1),
    failed_count integer  not null,
    locked_until timestamptz
);
insert into demo_login_lock (id, failed_count) values (1, 0);
