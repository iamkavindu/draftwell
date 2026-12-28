create table media (
    id           uuid primary key,
    site_id      uuid not null references site,
    content_type text not null check (content_type in ('image/jpeg', 'image/png')),
    created_at   timestamptz not null
);

create index on media (site_id);
