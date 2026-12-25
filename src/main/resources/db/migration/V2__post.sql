create table post (
    id         uuid primary key,
    site_id    uuid not null references site,
    title      text not null default '',
    markdown   text not null default '',
    excerpt    text,
    tags       varchar(50)[] not null default '{}',
    status     text not null default 'DRAFT'
               check (status in ('DRAFT', 'PUBLISHED', 'UNPUBLISHED')),
    created_at timestamptz not null,
    updated_at timestamptz not null,
    version    bigint not null
);

create index on post (site_id, updated_at desc);
