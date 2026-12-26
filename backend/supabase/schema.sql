-- Turbo Enhancer Communities: database for Supabase (free plan).
-- Run this whole file once in the Supabase dashboard: SQL Editor > New query > paste > Run.
-- It is safe to run again: it creates what is missing and replaces functions and policies.
--
-- Security model: the app only ever has the public "anon" (publishable) key. Every table has
-- row level security, so a user can only change their own rows, and moderators act through
-- checked functions. Never put the service_role (secret) key in the app or on the website.

create extension if not exists citext;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------

create table if not exists public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  username citext not null unique check (username ~ '^[A-Za-z0-9_]{3,20}$'),
  display_name text check (char_length(display_name) <= 40),
  bio text check (char_length(bio) <= 300),
  device_codename text check (device_codename ~ '^[a-z0-9_]{2,32}$'),
  device_name text check (char_length(device_name) <= 60),
  role text not null default 'user' check (role in ('user', 'admin')),
  karma integer not null default 0,
  accepted_rules_at timestamptz,
  banned_until timestamptz,
  ban_reason text,
  created_at timestamptz not null default now()
);

create table if not exists public.communities (
  id bigint generated always as identity primary key,
  slug text not null unique check (slug ~ '^[a-z0-9_-]{2,32}$'),
  kind text not null default 'device' check (kind in ('device', 'topic')),
  name text not null check (char_length(name) between 2 and 60),
  codename text unique check (codename ~ '^[a-z0-9_]{2,32}$'),
  description text check (char_length(description) <= 1000),
  rules text check (char_length(rules) <= 4000),
  member_count integer not null default 0,
  post_count integer not null default 0,
  created_at timestamptz not null default now()
);

create table if not exists public.community_members (
  community_id bigint not null references public.communities (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  role text not null default 'member' check (role in ('member', 'moderator')),
  notify boolean not null default false,
  joined_at timestamptz not null default now(),
  primary key (community_id, user_id)
);
create index if not exists community_members_user on public.community_members (user_id);

create table if not exists public.community_bans (
  community_id bigint not null references public.communities (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  until timestamptz,
  reason text,
  banned_by uuid references public.profiles (id) on delete set null,
  created_at timestamptz not null default now(),
  primary key (community_id, user_id)
);

create table if not exists public.posts (
  id bigint generated always as identity primary key,
  community_id bigint not null references public.communities (id) on delete cascade,
  author_id uuid not null references public.profiles (id) on delete cascade,
  kind text not null default 'post' check (kind in ('post', 'question', 'update_review')),
  flair text check (flair in ('Bug', 'Update', 'Question', 'Tip', 'Battery', 'Camera', 'Performance',
                              'Customisation', 'Showcase', 'News', 'Discussion')),
  title text not null check (char_length(title) between 3 and 300),
  body text not null default '' check (char_length(body) <= 10000),
  build text check (char_length(build) <= 60),
  rating smallint check (rating between 1 and 5),
  image_paths text[] not null default '{}' check (cardinality(image_paths) <= 4),
  score integer not null default 0,
  upvotes integer not null default 0,
  downvotes integer not null default 0,
  comment_count integer not null default 0,
  report_count integer not null default 0,
  removed boolean not null default false,
  removed_reason text,
  locked boolean not null default false,
  pinned boolean not null default false,
  created_at timestamptz not null default now(),
  edited_at timestamptz
);
create index if not exists posts_community_created on public.posts (community_id, created_at desc);
create index if not exists posts_author on public.posts (author_id);
create index if not exists posts_build on public.posts (build) where build is not null;

create table if not exists public.comments (
  id bigint generated always as identity primary key,
  post_id bigint not null references public.posts (id) on delete cascade,
  parent_id bigint references public.comments (id) on delete set null,
  author_id uuid not null references public.profiles (id) on delete cascade,
  depth smallint not null default 0,
  body text not null check (char_length(body) between 1 and 5000),
  score integer not null default 0,
  report_count integer not null default 0,
  removed boolean not null default false,
  removed_reason text,
  created_at timestamptz not null default now(),
  edited_at timestamptz
);
create index if not exists comments_post on public.comments (post_id, created_at);
create index if not exists comments_author on public.comments (author_id);

create table if not exists public.post_votes (
  post_id bigint not null references public.posts (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  value smallint not null check (value in (-1, 1)),
  primary key (post_id, user_id)
);

create table if not exists public.comment_votes (
  comment_id bigint not null references public.comments (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  value smallint not null check (value in (-1, 1)),
  primary key (comment_id, user_id)
);

create table if not exists public.saved_posts (
  user_id uuid not null references public.profiles (id) on delete cascade,
  post_id bigint not null references public.posts (id) on delete cascade,
  saved_at timestamptz not null default now(),
  primary key (user_id, post_id)
);

create table if not exists public.follows (
  follower_id uuid not null references public.profiles (id) on delete cascade,
  followee_id uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (follower_id, followee_id),
  check (follower_id <> followee_id)
);

create table if not exists public.blocks (
  blocker_id uuid not null references public.profiles (id) on delete cascade,
  blocked_id uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);

create table if not exists public.reports (
  id bigint generated always as identity primary key,
  reporter_id uuid references public.profiles (id) on delete set null,
  target_type text not null check (target_type in ('post', 'comment', 'user')),
  target_id text not null,
  community_id bigint references public.communities (id) on delete cascade,
  reason text not null check (reason in ('spam', 'harassment', 'hate', 'sexual', 'violence', 'self_harm',
                                         'illegal', 'malware', 'misinformation', 'personal_info', 'other')),
  details text check (char_length(details) <= 1000),
  status text not null default 'open' check (status in ('open', 'actioned', 'dismissed')),
  handled_by uuid references public.profiles (id) on delete set null,
  handled_at timestamptz,
  created_at timestamptz not null default now(),
  unique (reporter_id, target_type, target_id)
);
create index if not exists reports_open on public.reports (status, created_at);

create table if not exists public.notifications (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles (id) on delete cascade,
  kind text not null check (kind in ('reply_post', 'reply_comment', 'new_post', 'follow', 'mod')),
  actor_id uuid references public.profiles (id) on delete cascade,
  community_id bigint references public.communities (id) on delete cascade,
  post_id bigint references public.posts (id) on delete cascade,
  comment_id bigint references public.comments (id) on delete cascade,
  message text,
  read boolean not null default false,
  created_at timestamptz not null default now()
);
create index if not exists notifications_user on public.notifications (user_id, created_at desc);

create table if not exists public.mod_log (
  id bigint generated always as identity primary key,
  community_id bigint references public.communities (id) on delete cascade,
  moderator_id uuid references public.profiles (id) on delete set null,
  action text not null,
  target_type text,
  target_id text,
  reason text,
  created_at timestamptz not null default now()
);

-- ---------------------------------------------------------------------------
-- Helper functions (security definer, so policies can call them without loops)
-- ---------------------------------------------------------------------------

create or replace function public.is_admin() returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from profiles where id = auth.uid() and role = 'admin');
$$;

create or replace function public.is_mod(cid bigint) returns boolean
language sql stable security definer set search_path = public as $$
  select public.is_admin() or exists (
    select 1 from community_members where community_id = cid and user_id = auth.uid() and role = 'moderator');
$$;

create or replace function public.can_post(cid bigint) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from profiles p
    where p.id = auth.uid()
      and p.accepted_rules_at is not null
      and (p.banned_until is null or p.banned_until < now()))
  and not exists (
    select 1 from community_bans b
    where b.community_id = cid and b.user_id = auth.uid() and (b.until is null or b.until > now()));
$$;

create or replace function public.blocked_by_me(other uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from blocks where blocker_id = auth.uid() and blocked_id = other);
$$;

-- ---------------------------------------------------------------------------
-- Row level security
-- ---------------------------------------------------------------------------

alter table public.profiles enable row level security;
alter table public.communities enable row level security;
alter table public.community_members enable row level security;
alter table public.community_bans enable row level security;
alter table public.posts enable row level security;
alter table public.comments enable row level security;
alter table public.post_votes enable row level security;
alter table public.comment_votes enable row level security;
alter table public.saved_posts enable row level security;
alter table public.follows enable row level security;
alter table public.blocks enable row level security;
alter table public.reports enable row level security;
alter table public.notifications enable row level security;
alter table public.mod_log enable row level security;

-- Column-level rights: users may only write the columns listed here. Everything else
-- (role, karma, bans, scores, removed flags, counts) changes only through triggers and checked functions.
revoke insert, update on public.profiles from anon, authenticated;
grant insert (id, username, display_name, bio, device_codename, device_name) on public.profiles to authenticated;
grant update (display_name, bio, device_codename, device_name, accepted_rules_at) on public.profiles to authenticated;

revoke insert, update, delete on public.communities from anon, authenticated;

revoke insert, update on public.posts from anon, authenticated;
grant insert (community_id, author_id, kind, flair, title, body, build, rating, image_paths) on public.posts to authenticated;
grant update (title, body, flair) on public.posts to authenticated;

revoke insert, update on public.comments from anon, authenticated;
grant insert (post_id, parent_id, author_id, body) on public.comments to authenticated;
grant update (body) on public.comments to authenticated;

revoke update on public.reports from anon, authenticated;
revoke insert on public.reports from anon, authenticated;
grant insert (reporter_id, target_type, target_id, reason, details) on public.reports to authenticated;

revoke update on public.notifications from anon, authenticated;
grant update (read) on public.notifications to authenticated;
revoke insert on public.notifications from anon, authenticated;
revoke insert, update, delete on public.mod_log from anon, authenticated;
revoke insert, update, delete on public.community_bans from anon, authenticated;

revoke update on public.community_members from anon, authenticated;
grant update (notify) on public.community_members to authenticated;
revoke insert on public.community_members from anon, authenticated;
grant insert (community_id, user_id, notify) on public.community_members to authenticated;

-- profiles
drop policy if exists profiles_read on public.profiles;
create policy profiles_read on public.profiles for select using (true);
drop policy if exists profiles_insert on public.profiles;
create policy profiles_insert on public.profiles for insert to authenticated with check (id = auth.uid());
drop policy if exists profiles_update on public.profiles;
create policy profiles_update on public.profiles for update to authenticated using (id = auth.uid()) with check (id = auth.uid());

-- communities: anyone can read
drop policy if exists communities_read on public.communities;
create policy communities_read on public.communities for select using (true);

-- members
drop policy if exists members_read on public.community_members;
create policy members_read on public.community_members for select using (true);
drop policy if exists members_join on public.community_members;
create policy members_join on public.community_members for insert to authenticated with check (user_id = auth.uid());
drop policy if exists members_update on public.community_members;
create policy members_update on public.community_members for update to authenticated using (user_id = auth.uid());
drop policy if exists members_leave on public.community_members;
create policy members_leave on public.community_members for delete to authenticated using (user_id = auth.uid());

-- bans: the banned person and moderators can see them
drop policy if exists bans_read on public.community_bans;
create policy bans_read on public.community_bans for select to authenticated using (user_id = auth.uid() or public.is_mod(community_id));

-- posts
drop policy if exists posts_read on public.posts;
create policy posts_read on public.posts for select using (
  (not removed and not public.blocked_by_me(author_id)) or author_id = auth.uid() or public.is_mod(community_id));
drop policy if exists posts_insert on public.posts;
create policy posts_insert on public.posts for insert to authenticated with check (
  author_id = auth.uid() and public.can_post(community_id));
drop policy if exists posts_update on public.posts;
create policy posts_update on public.posts for update to authenticated using (author_id = auth.uid() and not removed)
  with check (author_id = auth.uid());
drop policy if exists posts_delete on public.posts;
create policy posts_delete on public.posts for delete to authenticated using (author_id = auth.uid() or public.is_admin());

-- comments
drop policy if exists comments_read on public.comments;
create policy comments_read on public.comments for select using (
  exists (select 1 from posts p where p.id = post_id));
drop policy if exists comments_insert on public.comments;
create policy comments_insert on public.comments for insert to authenticated with check (
  author_id = auth.uid() and exists (
    select 1 from posts p where p.id = post_id and not p.locked and not p.removed and public.can_post(p.community_id)));
drop policy if exists comments_update on public.comments;
create policy comments_update on public.comments for update to authenticated using (author_id = auth.uid() and not removed)
  with check (author_id = auth.uid());
drop policy if exists comments_delete on public.comments;
create policy comments_delete on public.comments for delete to authenticated using (author_id = auth.uid() or public.is_admin());

-- votes: you see and change only your own
drop policy if exists post_votes_own on public.post_votes;
create policy post_votes_own on public.post_votes for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
drop policy if exists comment_votes_own on public.comment_votes;
create policy comment_votes_own on public.comment_votes for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

-- saved, blocks: private to you
drop policy if exists saved_own on public.saved_posts;
create policy saved_own on public.saved_posts for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
drop policy if exists blocks_own on public.blocks;
create policy blocks_own on public.blocks for all to authenticated using (blocker_id = auth.uid()) with check (blocker_id = auth.uid());

-- follows: public list, you change only your own
drop policy if exists follows_read on public.follows;
create policy follows_read on public.follows for select using (true);
drop policy if exists follows_write on public.follows;
create policy follows_write on public.follows for insert to authenticated with check (follower_id = auth.uid());
drop policy if exists follows_delete on public.follows;
create policy follows_delete on public.follows for delete to authenticated using (follower_id = auth.uid());

-- reports: you file and see your own; moderators see their community's; admins see all
drop policy if exists reports_insert on public.reports;
create policy reports_insert on public.reports for insert to authenticated with check (reporter_id = auth.uid());
drop policy if exists reports_read on public.reports;
create policy reports_read on public.reports for select to authenticated using (
  reporter_id = auth.uid() or public.is_admin() or (community_id is not null and public.is_mod(community_id)));

-- notifications: yours only
drop policy if exists notifications_own on public.notifications;
create policy notifications_own on public.notifications for select to authenticated using (user_id = auth.uid());
drop policy if exists notifications_mark on public.notifications;
create policy notifications_mark on public.notifications for update to authenticated using (user_id = auth.uid());
drop policy if exists notifications_delete on public.notifications;
create policy notifications_delete on public.notifications for delete to authenticated using (user_id = auth.uid());

-- mod log: moderators of that community and admins
drop policy if exists modlog_read on public.mod_log;
create policy modlog_read on public.mod_log for select to authenticated using (public.is_admin() or public.is_mod(community_id));

-- ---------------------------------------------------------------------------
-- Triggers: counts, scores, karma, limits, notifications, auto-hide
-- ---------------------------------------------------------------------------

create or replace function public.trg_member_count() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    update communities set member_count = member_count + 1 where id = new.community_id;
  elsif tg_op = 'DELETE' then
    update communities set member_count = greatest(member_count - 1, 0) where id = old.community_id;
  end if;
  return null;
end $$;
drop trigger if exists member_count on public.community_members;
create trigger member_count after insert or delete on public.community_members
  for each row execute function public.trg_member_count();

-- Rate limits and clean-up before a post goes in.
create or replace function public.trg_post_before() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if (select count(*) from posts where author_id = new.author_id and created_at > now() - interval '1 hour')
     >= (case when coalesce((auth.jwt() ->> 'is_anonymous')::boolean, false) then 3 else 8 end) then
    raise exception 'You have posted a lot in the last hour. Please wait a little.';
  end if;
  new.title := btrim(new.title);
  if exists (select 1 from unnest(new.image_paths) x where x not like new.author_id::text || '/%') then
    raise exception 'Pictures must be uploaded by the person posting';
  end if;
  if new.kind <> 'update_review' then new.rating := null; end if;
  return new;
end $$;
drop trigger if exists post_before on public.posts;
create trigger post_before before insert on public.posts for each row execute function public.trg_post_before();

create or replace function public.trg_post_edit() returns trigger
language plpgsql as $$
begin
  if new.title is distinct from old.title or new.body is distinct from old.body or new.flair is distinct from old.flair then
    new.edited_at := now();
  end if;
  return new;
end $$;
drop trigger if exists post_edit on public.posts;
create trigger post_edit before update on public.posts for each row execute function public.trg_post_edit();

create or replace function public.trg_post_after() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    update communities set post_count = post_count + 1 where id = new.community_id;
    -- Members who turned the bell on hear about new posts (capped so a big community stays light).
    insert into notifications (user_id, kind, actor_id, community_id, post_id)
      select m.user_id, 'new_post', new.author_id, new.community_id, new.id
      from community_members m
      where m.community_id = new.community_id and m.notify and m.user_id <> new.author_id
        and not exists (select 1 from blocks b where b.blocker_id = m.user_id and b.blocked_id = new.author_id)
      limit 2000;
  elsif tg_op = 'DELETE' then
    update communities set post_count = greatest(post_count - 1, 0) where id = old.community_id;
  end if;
  return null;
end $$;
drop trigger if exists post_after on public.posts;
create trigger post_after after insert or delete on public.posts for each row execute function public.trg_post_after();

create or replace function public.trg_comment_before() returns trigger
language plpgsql security definer set search_path = public as $$
declare parent_depth smallint;
begin
  if (select count(*) from comments where author_id = new.author_id and created_at > now() - interval '1 hour') >= 60 then
    raise exception 'You have commented a lot in the last hour. Please wait a little.';
  end if;
  if new.parent_id is not null then
    select depth into parent_depth from comments where id = new.parent_id and post_id = new.post_id;
    if parent_depth is null then raise exception 'The comment you replied to is not on this post.'; end if;
    new.depth := least(parent_depth + 1, 8);
  else
    new.depth := 0;
  end if;
  return new;
end $$;
drop trigger if exists comment_before on public.comments;
create trigger comment_before before insert on public.comments for each row execute function public.trg_comment_before();

create or replace function public.trg_comment_edit() returns trigger
language plpgsql as $$
begin
  if new.body is distinct from old.body then new.edited_at := now(); end if;
  return new;
end $$;
drop trigger if exists comment_edit on public.comments;
create trigger comment_edit before update on public.comments for each row execute function public.trg_comment_edit();

create or replace function public.trg_comment_after() returns trigger
language plpgsql security definer set search_path = public as $$
declare target uuid; k text;
begin
  if tg_op = 'INSERT' then
    update posts set comment_count = comment_count + 1 where id = new.post_id;
    if new.parent_id is not null then
      select author_id into target from comments where id = new.parent_id; k := 'reply_comment';
    else
      select author_id into target from posts where id = new.post_id; k := 'reply_post';
    end if;
    if target is not null and target <> new.author_id
       and not exists (select 1 from blocks b where b.blocker_id = target and b.blocked_id = new.author_id) then
      insert into notifications (user_id, kind, actor_id, post_id, comment_id, community_id)
        select target, k, new.author_id, new.post_id, new.id, p.community_id from posts p where p.id = new.post_id;
    end if;
  elsif tg_op = 'DELETE' then
    update posts set comment_count = greatest(comment_count - 1, 0) where id = old.post_id;
  end if;
  return null;
end $$;
drop trigger if exists comment_after on public.comments;
create trigger comment_after after insert or delete on public.comments for each row execute function public.trg_comment_after();

create or replace function public.trg_post_vote() returns trigger
language plpgsql security definer set search_path = public as $$
declare d integer; up integer; dn integer; pid bigint; author uuid;
begin
  pid := coalesce(new.post_id, old.post_id);
  d := coalesce(new.value, 0) - coalesce(old.value, 0);
  up := (case when new.value = 1 then 1 else 0 end) - (case when old.value = 1 then 1 else 0 end);
  dn := (case when new.value = -1 then 1 else 0 end) - (case when old.value = -1 then 1 else 0 end);
  update posts set score = score + d, upvotes = upvotes + up, downvotes = downvotes + dn
    where id = pid returning author_id into author;
  if author is not null and author <> coalesce(new.user_id, old.user_id) then
    update profiles set karma = karma + d where id = author;
  end if;
  return null;
end $$;
drop trigger if exists post_vote on public.post_votes;
create trigger post_vote after insert or update or delete on public.post_votes for each row execute function public.trg_post_vote();

create or replace function public.trg_comment_vote() returns trigger
language plpgsql security definer set search_path = public as $$
declare d integer; cid bigint; author uuid;
begin
  cid := coalesce(new.comment_id, old.comment_id);
  d := coalesce(new.value, 0) - coalesce(old.value, 0);
  update comments set score = score + d where id = cid returning author_id into author;
  if author is not null and author <> coalesce(new.user_id, old.user_id) then
    update profiles set karma = karma + d where id = author;
  end if;
  return null;
end $$;
drop trigger if exists comment_vote on public.comment_votes;
create trigger comment_vote after insert or update or delete on public.comment_votes for each row execute function public.trg_comment_vote();

create or replace function public.trg_follow() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from blocks b where b.blocker_id = new.followee_id and b.blocked_id = new.follower_id) then
    insert into notifications (user_id, kind, actor_id) values (new.followee_id, 'follow', new.follower_id);
  end if;
  return null;
end $$;
drop trigger if exists follow_notify on public.follows;
create trigger follow_notify after insert on public.follows for each row execute function public.trg_follow();

-- Blocking someone also removes follows both ways.
create or replace function public.trg_block() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  delete from follows where (follower_id = new.blocker_id and followee_id = new.blocked_id)
                         or (follower_id = new.blocked_id and followee_id = new.blocker_id);
  return null;
end $$;
drop trigger if exists block_cleanup on public.blocks;
create trigger block_cleanup after insert on public.blocks for each row execute function public.trg_block();

-- Reports: fill in the community, and hide a post or comment once 3 different people report it,
-- until a moderator looks at it.
create or replace function public.trg_report_before() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if (select count(*) from reports where reporter_id = new.reporter_id and created_at > now() - interval '1 hour') >= 20 then
    raise exception 'Too many reports in the last hour.';
  end if;
  if new.target_type = 'post' then
    select community_id into new.community_id from posts where id = new.target_id::bigint;
    if not found then raise exception 'That post is gone'; end if;
  elsif new.target_type = 'comment' then
    select p.community_id into new.community_id from comments c join posts p on p.id = c.post_id where c.id = new.target_id::bigint;
    if not found then raise exception 'That comment is gone'; end if;
  elsif not exists (select 1 from profiles where id = new.target_id::uuid) then
    raise exception 'That account is gone';
  end if;
  return new;
end $$;
drop trigger if exists report_before on public.reports;
create trigger report_before before insert on public.reports for each row execute function public.trg_report_before();

create or replace function public.trg_report_after() returns trigger
language plpgsql security definer set search_path = public as $$
declare n integer;
begin
  select count(distinct reporter_id) into n from reports
    where target_type = new.target_type and target_id = new.target_id and status = 'open';
  if new.target_type = 'post' then
    update posts set report_count = n,
      removed = case when n >= 3 then true else removed end,
      removed_reason = case when n >= 3 and not removed then 'Hidden after several reports, waiting for a moderator' else removed_reason end
      where id = new.target_id::bigint;
  elsif new.target_type = 'comment' then
    update comments set report_count = n,
      removed = case when n >= 3 then true else removed end,
      removed_reason = case when n >= 3 and not removed then 'Hidden after several reports, waiting for a moderator' else removed_reason end
      where id = new.target_id::bigint;
  end if;
  return null;
end $$;
drop trigger if exists report_after on public.reports;
create trigger report_after after insert on public.reports for each row execute function public.trg_report_after();

-- ---------------------------------------------------------------------------
-- Views the app reads (security_invoker: they obey the same row level security)
-- ---------------------------------------------------------------------------

create or replace view public.post_feed with (security_invoker = true) as
select p.id, p.community_id, c.slug as community_slug, c.name as community_name, c.kind as community_kind,
       p.author_id, a.username as author_username, a.device_name as author_device, a.role as author_role,
       p.kind, p.flair, p.title, p.body, p.build, p.rating, p.image_paths,
       p.score, p.upvotes, p.downvotes, p.comment_count, p.removed, p.removed_reason, p.locked, p.pinned,
       p.created_at, p.edited_at,
       (select v.value from post_votes v where v.post_id = p.id and v.user_id = auth.uid()) as my_vote,
       exists (select 1 from saved_posts s where s.post_id = p.id and s.user_id = auth.uid()) as saved,
       -- Reddit-style "hot": score against age, so new posts get a fair chance.
       (sign(p.score::numeric) * log(greatest(abs(p.score), 1)::numeric) + extract(epoch from p.created_at)::numeric / 45000.0)::double precision as hot
from posts p
join communities c on c.id = p.community_id
join profiles a on a.id = p.author_id;

create or replace view public.comment_feed with (security_invoker = true) as
select cm.id, cm.post_id, cm.parent_id, cm.depth, cm.author_id, a.username as author_username, a.role as author_role,
       case when cm.removed and cm.author_id <> coalesce(auth.uid(), '00000000-0000-0000-0000-000000000000'::uuid)
                 and not public.is_mod(p.community_id) then '[removed by a moderator]'
            when public.blocked_by_me(cm.author_id) then '[from someone you blocked]'
            else cm.body end as body,
       cm.score, cm.removed, cm.created_at, cm.edited_at,
       (select v.value from comment_votes v where v.comment_id = cm.id and v.user_id = auth.uid()) as my_vote
from comments cm
join posts p on p.id = cm.post_id
join profiles a on a.id = cm.author_id;

create or replace view public.notification_feed with (security_invoker = true) as
select n.id, n.kind, n.read, n.created_at, n.message, n.post_id, n.comment_id, n.community_id,
       a.username as actor_username, p.title as post_title, c.name as community_name
from notifications n
left join profiles a on a.id = n.actor_id
left join posts p on p.id = n.post_id
left join communities c on c.id = n.community_id
where n.user_id = auth.uid();

-- Update reviews by build: how people rate each ROM build (feeds a "safe to update" score later).
create or replace view public.build_ratings with (security_invoker = true) as
select c.codename, p.build, count(*) as reviews, round(avg(p.rating)::numeric, 2) as avg_rating, max(p.created_at) as last_review
from posts p join communities c on c.id = p.community_id
where p.kind = 'update_review' and p.rating is not null and p.build is not null and not p.removed
group by c.codename, p.build;

grant select on public.post_feed, public.comment_feed, public.build_ratings to anon, authenticated;
grant select on public.notification_feed to authenticated;

-- ---------------------------------------------------------------------------
-- Functions the app calls
-- ---------------------------------------------------------------------------

-- Finds or makes the community for a phone, from its codename (any Xiaomi, Redmi or POCO phone).
create or replace function public.ensure_device_community(p_codename text, p_name text)
returns bigint language plpgsql security definer set search_path = public as $$
declare cid bigint; code text := lower(btrim(p_codename)); nm text := left(btrim(p_name), 60);
begin
  if code !~ '^[a-z0-9_]{2,32}$' then raise exception 'Not a valid codename'; end if;
  select id into cid from communities where codename = code;
  if cid is not null then return cid; end if;
  if auth.uid() is null then raise exception 'Sign in to start a community for this phone'; end if;
  if char_length(coalesce(nm, '')) < 2 then nm := code; end if;
  insert into communities (slug, kind, name, codename, description, rules)
    values (code, 'device', nm, code,
            'Owners of the ' || nm || ' (' || code || ') talking about updates, problems, tips and new features.',
            null)
    on conflict (codename) do update set codename = excluded.codename
    returning id into cid;
  return cid;
end $$;

-- Takes your rules acceptance with a time stamp (the app shows the rules first).
create or replace function public.accept_rules() returns void
language sql security definer set search_path = public as $$
  update profiles set accepted_rules_at = now() where id = auth.uid();
$$;

-- Moderators: remove or restore, lock, pin a post.
create or replace function public.mod_post(p_post bigint, p_removed boolean default null, p_locked boolean default null,
                                           p_pinned boolean default null, p_reason text default null)
returns void language plpgsql security definer set search_path = public as $$
declare cid bigint;
begin
  select community_id into cid from posts where id = p_post;
  if cid is null then raise exception 'Post not found'; end if;
  if not public.is_mod(cid) then raise exception 'Only moderators can do this'; end if;
  update posts set removed = coalesce(p_removed, removed),
                   removed_reason = case when p_removed is true then left(p_reason, 300) when p_removed is false then null else removed_reason end,
                   locked = coalesce(p_locked, locked), pinned = coalesce(p_pinned, pinned)
    where id = p_post;
  insert into mod_log (community_id, moderator_id, action, target_type, target_id, reason)
    values (cid, auth.uid(),
            concat_ws(',', case when p_removed then 'remove' when p_removed is false then 'restore' end,
                           case when p_locked then 'lock' when p_locked is false then 'unlock' end,
                           case when p_pinned then 'pin' when p_pinned is false then 'unpin' end),
            'post', p_post::text, left(p_reason, 300));
  if p_removed is true then
    update reports set status = 'actioned', handled_by = auth.uid(), handled_at = now()
      where target_type = 'post' and target_id = p_post::text and status = 'open';
    insert into notifications (user_id, kind, actor_id, community_id, post_id, message)
      select author_id, 'mod', auth.uid(), cid, id, 'A moderator removed your post' || coalesce(': ' || left(p_reason, 200), '')
      from posts where id = p_post;
  end if;
end $$;

create or replace function public.mod_comment(p_comment bigint, p_removed boolean, p_reason text default null)
returns void language plpgsql security definer set search_path = public as $$
declare cid bigint;
begin
  select p.community_id into cid from comments c join posts p on p.id = c.post_id where c.id = p_comment;
  if cid is null then raise exception 'Comment not found'; end if;
  if not public.is_mod(cid) then raise exception 'Only moderators can do this'; end if;
  update comments set removed = p_removed, removed_reason = case when p_removed then left(p_reason, 300) end where id = p_comment;
  insert into mod_log (community_id, moderator_id, action, target_type, target_id, reason)
    values (cid, auth.uid(), case when p_removed then 'remove' else 'restore' end, 'comment', p_comment::text, left(p_reason, 300));
  if p_removed then
    update reports set status = 'actioned', handled_by = auth.uid(), handled_at = now()
      where target_type = 'comment' and target_id = p_comment::text and status = 'open';
  end if;
end $$;

-- Closes reports on something without action (the content stays, and is shown again if it was auto-hidden).
create or replace function public.mod_dismiss(p_type text, p_target text)
returns void language plpgsql security definer set search_path = public as $$
declare cid bigint;
begin
  if p_type = 'post' then select community_id into cid from posts where id = p_target::bigint;
  elsif p_type = 'comment' then select p.community_id into cid from comments c join posts p on p.id = c.post_id where c.id = p_target::bigint;
  end if;
  if not (public.is_admin() or (cid is not null and public.is_mod(cid))) then raise exception 'Only moderators can do this'; end if;
  update reports set status = 'dismissed', handled_by = auth.uid(), handled_at = now()
    where target_type = p_type and target_id = p_target and status = 'open';
  if p_type = 'post' then
    update posts set removed = false, removed_reason = null, report_count = 0
      where id = p_target::bigint and removed_reason like 'Hidden after several reports%';
  elsif p_type = 'comment' then
    update comments set removed = false, removed_reason = null, report_count = 0
      where id = p_target::bigint and removed_reason like 'Hidden after several reports%';
  end if;
  insert into mod_log (community_id, moderator_id, action, target_type, target_id) values (cid, auth.uid(), 'dismiss', p_type, p_target);
end $$;

-- Ban from one community (moderators) or from all communities (admin, p_community null). p_days null = permanent.
create or replace function public.mod_ban(p_user uuid, p_community bigint, p_days integer, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
declare until_ts timestamptz := case when p_days is null then null else now() + make_interval(days => p_days) end;
begin
  if p_user = auth.uid() then raise exception 'You cannot ban yourself'; end if;
  if p_community is null then
    if not public.is_admin() then raise exception 'Only the admin can ban from every community'; end if;
    update profiles set banned_until = coalesce(until_ts, 'infinity'::timestamptz), ban_reason = left(p_reason, 300) where id = p_user;
  else
    if not public.is_mod(p_community) then raise exception 'Only moderators can do this'; end if;
    insert into community_bans (community_id, user_id, until, reason, banned_by)
      values (p_community, p_user, until_ts, left(p_reason, 300), auth.uid())
      on conflict (community_id, user_id) do update set until = excluded.until, reason = excluded.reason, banned_by = excluded.banned_by;
  end if;
  insert into mod_log (community_id, moderator_id, action, target_type, target_id, reason)
    values (p_community, auth.uid(), 'ban' || coalesce(' ' || p_days || 'd', ' permanent'), 'user', p_user::text, left(p_reason, 300));
  update reports set status = 'actioned', handled_by = auth.uid(), handled_at = now()
    where target_type = 'user' and target_id = p_user::text and status = 'open';
end $$;

create or replace function public.mod_unban(p_user uuid, p_community bigint)
returns void language plpgsql security definer set search_path = public as $$
begin
  if p_community is null then
    if not public.is_admin() then raise exception 'Only the admin can do this'; end if;
    update profiles set banned_until = null, ban_reason = null where id = p_user;
  else
    if not public.is_mod(p_community) then raise exception 'Only moderators can do this'; end if;
    delete from community_bans where community_id = p_community and user_id = p_user;
  end if;
  insert into mod_log (community_id, moderator_id, action, target_type, target_id) values (p_community, auth.uid(), 'unban', 'user', p_user::text);
end $$;

-- Admin: make someone a moderator of a community (they must have joined it), or take it away.
create or replace function public.admin_set_moderator(p_username text, p_community bigint, p_moderator boolean)
returns void language plpgsql security definer set search_path = public as $$
declare uid uuid;
begin
  if not public.is_admin() then raise exception 'Only the admin can do this'; end if;
  select id into uid from profiles where username = p_username::citext;
  if uid is null then raise exception 'No user with that name'; end if;
  insert into community_members (community_id, user_id, role) values (p_community, uid, case when p_moderator then 'moderator' else 'member' end)
    on conflict (community_id, user_id) do update set role = excluded.role;
  insert into mod_log (community_id, moderator_id, action, target_type, target_id)
    values (p_community, auth.uid(), case when p_moderator then 'add moderator' else 'remove moderator' end, 'user', uid::text);
end $$;

-- Moderators: edit a community's description and rules.
create or replace function public.mod_edit_community(p_community bigint, p_description text, p_rules text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_mod(p_community) then raise exception 'Only moderators can do this'; end if;
  update communities set description = left(p_description, 1000), rules = left(p_rules, 4000) where id = p_community;
  insert into mod_log (community_id, moderator_id, action) values (p_community, auth.uid(), 'edit rules');
end $$;

-- Admin: new topic community (for example "HyperOS 4 beta").
create or replace function public.admin_create_topic(p_slug text, p_name text, p_description text)
returns bigint language plpgsql security definer set search_path = public as $$
declare cid bigint;
begin
  if not public.is_admin() then raise exception 'Only the admin can do this'; end if;
  insert into communities (slug, kind, name, description) values (lower(p_slug), 'topic', p_name, p_description) returning id into cid;
  return cid;
end $$;

-- Edits (the app has no PATCH support, so changes go through these; they obey row level security).
create or replace function public.edit_post(p_post bigint, p_title text, p_body text, p_flair text)
returns void language sql security invoker set search_path = public as $$
  update posts set title = p_title, body = coalesce(p_body, ''), flair = p_flair where id = p_post and author_id = auth.uid();
$$;

create or replace function public.edit_comment(p_comment bigint, p_body text)
returns void language sql security invoker set search_path = public as $$
  update comments set body = p_body where id = p_comment and author_id = auth.uid();
$$;

create or replace function public.update_profile(p_display_name text, p_bio text, p_device_codename text, p_device_name text)
returns void language sql security invoker set search_path = public as $$
  update profiles set display_name = nullif(btrim(p_display_name), ''), bio = nullif(btrim(p_bio), ''),
         device_codename = coalesce(p_device_codename, device_codename), device_name = coalesce(p_device_name, device_name)
   where id = auth.uid();
$$;

create or replace function public.mark_notifications_read(p_ids bigint[] default null)
returns void language sql security invoker set search_path = public as $$
  update notifications set read = true where user_id = auth.uid() and not read and (p_ids is null or id = any (p_ids));
$$;

create or replace function public.set_community_bell(p_community bigint, p_on boolean)
returns void language sql security invoker set search_path = public as $$
  update community_members set notify = p_on where community_id = p_community and user_id = auth.uid();
$$;

-- Is this username free? (Used while you type one.)
create or replace function public.username_available(p_username text) returns boolean
language sql stable security definer set search_path = public as $$
  select p_username ~ '^[A-Za-z0-9_]{3,20}$' and not exists (select 1 from profiles where username = p_username::citext)
     and lower(p_username) not in ('admin', 'administrator', 'moderator', 'mod', 'turboenhancer', 'turbo_enhancer',
                                   'xiaomi', 'hyperos', 'miui', 'support', 'official', 'system', 'deleted', 'removed');
$$;

-- Deletes your account and everything you posted. Your pictures are deleted by the app first
-- (Supabase does not allow deleting stored files from SQL).
create or replace function public.delete_my_account() returns void
language plpgsql security definer set search_path = public, auth as $$
begin
  if auth.uid() is null then raise exception 'Not signed in'; end if;
  delete from auth.users where id = auth.uid();
end $$;

revoke execute on function public.delete_my_account() from public, anon;
grant execute on function public.delete_my_account() to authenticated;
revoke execute on function public.admin_set_moderator(text, bigint, boolean) from public, anon;
grant execute on function public.admin_set_moderator(text, bigint, boolean) to authenticated;
revoke execute on function public.admin_create_topic(text, text, text) from public, anon;
grant execute on function public.admin_create_topic(text, text, text) to authenticated;
revoke execute on function public.mod_post(bigint, boolean, boolean, boolean, text) from public, anon;
grant execute on function public.mod_post(bigint, boolean, boolean, boolean, text) to authenticated;
revoke execute on function public.mod_comment(bigint, boolean, text) from public, anon;
grant execute on function public.mod_comment(bigint, boolean, text) to authenticated;
revoke execute on function public.mod_dismiss(text, text) from public, anon;
grant execute on function public.mod_dismiss(text, text) to authenticated;
revoke execute on function public.mod_ban(uuid, bigint, integer, text) from public, anon;
grant execute on function public.mod_ban(uuid, bigint, integer, text) to authenticated;
revoke execute on function public.mod_unban(uuid, bigint) from public, anon;
grant execute on function public.mod_unban(uuid, bigint) to authenticated;
revoke execute on function public.mod_edit_community(bigint, text, text) from public, anon;
grant execute on function public.mod_edit_community(bigint, text, text) to authenticated;
revoke execute on function public.accept_rules() from public, anon;
grant execute on function public.accept_rules() to authenticated;

revoke execute on function public.edit_post(bigint, text, text, text) from public, anon;
grant execute on function public.edit_post(bigint, text, text, text) to authenticated;
revoke execute on function public.edit_comment(bigint, text) from public, anon;
grant execute on function public.edit_comment(bigint, text) to authenticated;
revoke execute on function public.update_profile(text, text, text, text) from public, anon;
grant execute on function public.update_profile(text, text, text, text) to authenticated;
revoke execute on function public.mark_notifications_read(bigint[]) from public, anon;
grant execute on function public.mark_notifications_read(bigint[]) to authenticated;
revoke execute on function public.set_community_bell(bigint, boolean) from public, anon;
grant execute on function public.set_community_bell(bigint, boolean) to authenticated;
revoke execute on function public.ensure_device_community(text, text) from public, anon;
grant execute on function public.ensure_device_community(text, text) to authenticated;
grant execute on function public.ensure_device_community(text, text) to anon;

-- ---------------------------------------------------------------------------
-- Pictures: one public bucket; you can only upload into your own folder.
-- ---------------------------------------------------------------------------

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('community', 'community', true, 5242880, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do update set public = true, file_size_limit = 5242880, allowed_mime_types = array['image/jpeg', 'image/png', 'image/webp'];

drop policy if exists community_images_read on storage.objects;
create policy community_images_read on storage.objects for select using (bucket_id = 'community');
drop policy if exists community_images_upload on storage.objects;
create policy community_images_upload on storage.objects for insert to authenticated
  with check (bucket_id = 'community' and (storage.foldername(name))[1] = auth.uid()::text);
drop policy if exists community_images_delete on storage.objects;
create policy community_images_delete on storage.objects for delete to authenticated
  using (bucket_id = 'community' and (storage.foldername(name))[1] = auth.uid()::text);

-- ---------------------------------------------------------------------------
-- Starting communities
-- ---------------------------------------------------------------------------

insert into communities (slug, kind, name, description, rules) values
  ('hyperos', 'topic', 'HyperOS', 'Everything about HyperOS and MIUI on any Xiaomi, Redmi or POCO phone.', null),
  ('help', 'topic', 'Help desk', 'Ask for help with any Xiaomi, Redmi or POCO phone. Say your phone and build number.', null),
  ('updates', 'topic', 'Update news', 'New builds and rollouts. Post the build number and region.', null),
  ('customisation', 'topic', 'Themes and customisation', 'Home screens, themes, icons, fonts and widgets.', null),
  ('turbo-enhancer', 'topic', 'Turbo Enhancer app', 'Ideas, bugs and feedback for the Turbo Enhancer app.', null)
on conflict (slug) do nothing;

insert into communities (slug, kind, name, codename, description) values
  ('rothko', 'device', 'Xiaomi 14T Pro', 'rothko', 'Owners of the Xiaomi 14T Pro (rothko) talking about updates, problems, tips and new features.'),
  ('degas', 'device', 'Xiaomi 14T', 'degas', 'Owners of the Xiaomi 14T (degas) talking about updates, problems, tips and new features.'),
  ('goya', 'device', 'Xiaomi 15T', 'goya', 'Owners of the Xiaomi 15T (goya) talking about updates, problems, tips and new features.'),
  ('dada', 'device', 'Xiaomi 15', 'dada', 'Owners of the Xiaomi 15 (dada) talking about updates, problems, tips and new features.'),
  ('xuanyuan', 'device', 'Xiaomi 15 Ultra', 'xuanyuan', 'Owners of the Xiaomi 15 Ultra (xuanyuan) talking about updates, problems, tips and new features.'),
  ('warhol', 'device', 'Xiaomi 17T Pro', 'warhol', 'Owners of the Xiaomi 17T Pro (warhol) talking about updates, problems, tips and new features.'),
  ('chagall', 'device', 'Xiaomi 17T', 'chagall', 'Owners of the Xiaomi 17T (chagall) talking about updates, problems, tips and new features.'),
  ('miro', 'device', 'POCO F7 Ultra', 'miro', 'Owners of the POCO F7 Ultra (miro) talking about updates, problems, tips and new features.'),
  ('zorn', 'device', 'POCO F7 Pro', 'zorn', 'Owners of the POCO F7 Pro (zorn) talking about updates, problems, tips and new features.'),
  ('rodin', 'device', 'POCO X7 Pro', 'rodin', 'Owners of the POCO X7 Pro (rodin) talking about updates, problems, tips and new features.'),
  ('peridot', 'device', 'POCO F6', 'peridot', 'Owners of the POCO F6 (peridot) talking about updates, problems, tips and new features.'),
  ('amethyst', 'device', 'Redmi Note 14 Pro+ 5G', 'amethyst', 'Owners of the Redmi Note 14 Pro+ 5G (amethyst) talking about updates, problems, tips and new features.'),
  ('emerald', 'device', 'Redmi Note 13 Pro', 'emerald', 'Owners of the Redmi Note 13 Pro (emerald) talking about updates, problems, tips and new features.')
on conflict (slug) do nothing;
