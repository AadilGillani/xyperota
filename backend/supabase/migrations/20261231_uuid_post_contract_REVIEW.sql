-- REVIEW ONLY: optional UUID write contract. Not deployed by this branch.
-- Before applying: inspect exact production tables, RLS policies, image bucket policy and moderation.
-- Requires UUID communities and existing reviewed can_post(uuid), no policy bypass and no new table grants.
begin;
do $$
begin
    if not exists (select 1 from information_schema.columns where table_schema='public' and table_name='communities' and column_name='id' and data_type='uuid')
       or not exists (select 1 from information_schema.columns where table_schema='public' and table_name='posts' and column_name='community_id' and data_type='uuid')
       or not exists (select 1 from information_schema.columns where table_schema='public' and table_name='posts' and column_name='author_id' and data_type='uuid')
       or not exists (select 1 from information_schema.columns where table_schema='public' and table_name='posts' and column_name='image_paths' and udt_name='_text')
       or not exists (select 1 from information_schema.columns where table_schema='public' and table_name='posts' and column_name='kind')
       or to_regprocedure('public.can_post(uuid)') is null
       or (select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace
            where n.nspname='public' and c.relname in ('communities','posts','profiles') and c.relrowsecurity) <> 3
       or not exists (select 1 from pg_class c join pg_namespace n on n.oid=c.relnamespace
                      where n.nspname='storage' and c.relname='objects' and c.relrowsecurity)
       or not exists (select 1 from storage.buckets where id='community')
    then
        raise exception 'Live UUID contract is not yet compatible. Stop and review schema/RLS/storage first.';
    end if;
end $$;

-- Read-only capability for an actual authenticated account and live server room.
create or replace function public.xyper_uuid_room_capability(p_room uuid)
returns jsonb language sql stable security invoker set search_path='' as $$
    select jsonb_build_object(
        'version', 1,
        'room', p_room::text,
        'can_post', coalesce(auth.uid() is not null
            and exists(select 1 from public.communities where id=p_room)
            and public.can_post(p_room), false),
        'images', true
    );
$$;
revoke all on function public.xyper_uuid_room_capability(uuid) from public, anon;
grant execute on function public.xyper_uuid_room_capability(uuid) to authenticated;

-- Text and optional user-owned JPEG paths; RLS still applies to every row and object.
create or replace function public.xyper_uuid_publish_post(p_room uuid, p_title text, p_body text, p_paths text[])
returns jsonb language plpgsql security invoker set search_path='' as $$
declare
    actor uuid := auth.uid();
    post_key text;
    item text;
begin
    if actor is null or not coalesce(public.can_post(p_room),false) or
       not exists (select 1 from public.communities where id=p_room)
    then raise exception 'Posting is not permitted for this account and room' using errcode='42501'; end if;
    if p_title is null or char_length(btrim(p_title)) not between 3 and 300 or
       p_body is null or char_length(p_body)>10000 or
       p_paths is null or cardinality(p_paths)>4
    then raise exception 'Invalid post content'; end if;
    foreach item in array p_paths loop
        if item is null or split_part(item,'/',1)<>actor::text or
           split_part(item,'/',2) !~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}[.]jpg$' or
           item <> split_part(item,'/',1)||'/'||split_part(item,'/',2) or
           not exists(select 1 from storage.objects where bucket_id='community' and name=item)
        then raise exception 'Image must belong to the posting account and exist' using errcode='42501'; end if;
    end loop;
    if (select count(distinct path) from unnest(p_paths) as path) <> cardinality(p_paths)
    then raise exception 'Duplicate image attachment'; end if;
    -- Serialize submissions through this RPC for each user; do not replace existing server rate-limit triggers.
    perform pg_advisory_xact_lock(hashtextextended(actor::text,0));
    if (select count(*) from public.posts where author_id=actor and created_at>now()-interval '1 hour')>=
       (case when coalesce((auth.jwt()->>'is_anonymous')::boolean,false) then 3 else 8 end)
    then raise exception 'Posting rate limit reached'; end if;
    insert into public.posts(community_id,author_id,kind,title,body,image_paths)
    values(p_room,actor,'post',btrim(p_title),btrim(p_body),p_paths) returning id::text into post_key;
    return jsonb_build_object('published',true,'room',p_room::text,'post_id',post_key);
end $$;
revoke all on function public.xyper_uuid_publish_post(uuid,text,text,text[]) from public, anon;
grant execute on function public.xyper_uuid_publish_post(uuid,text,text,text[]) to authenticated;
commit;
