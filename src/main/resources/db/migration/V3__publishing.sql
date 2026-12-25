alter table post
  add column slug varchar(80),
  add column first_published_at timestamptz,
  add constraint post_site_slug_key unique (site_id, slug),
  add constraint post_id_site_key unique (id, site_id);

create table published_post (
  post_id        uuid primary key,
  site_id        uuid not null,
  slug           varchar(80) not null,
  title          text not null,
  excerpt        text not null,
  markdown       text not null,
  html           text not null,
  tags           varchar(50)[] not null,
  published_at   timestamptz not null,
  republished_at timestamptz not null,
  foreign key (post_id, site_id) references post (id, site_id) on delete cascade,
  unique (site_id, slug)
);
create index on published_post (site_id, published_at desc, post_id);
create index on published_post using gin (tags);
