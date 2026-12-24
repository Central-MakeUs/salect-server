-- 정하지 않은 회원은 null이다. 이 컬럼을 모르는 이전 버전 서버도 그대로 회원을 만들 수 있다
alter table users
    add column musinsa_grade smallint check (musinsa_grade between 1 and 9),
    add column budget integer check (budget between 1 and 100000000);
