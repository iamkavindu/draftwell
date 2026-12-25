create table app_user (
    id uuid primary key,
    provider text not null,
    subject text not null,
    email text,
    constraint uq_app_user_provider_subject unique (provider, subject)
);

create table site (
    id uuid primary key,
    owner_id uuid not null references app_user (id),
    site_key text not null unique
);

create index idx_site_owner on site (owner_id);
