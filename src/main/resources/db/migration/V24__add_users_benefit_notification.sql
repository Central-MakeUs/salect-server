-- 지금 있는 회원은 혜택 알림(광고)에 동의하지 않은 것으로 둔다. 이 컬럼을 모르는 이전 버전 서버도 그대로 회원을 만들 수 있다
alter table users
    add column is_benefit_notification_agreed boolean not null default false,
    add column benefit_notification_changed_at timestamptz;
