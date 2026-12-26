-- XyperOTA Communities: clean reset of the public schema.
-- Use this ONLY on a new, empty project, when a different Communities script was run before
-- schema.sql. It deletes every table, view and function in the "public" schema (with their data,
-- policies and triggers, including triggers on auth.users that call those functions).
-- It does not touch sign-in accounts (auth), stored files (storage) or extensions.
-- After it finishes, run schema.sql as one whole query.

do $$
declare r record;
begin
  -- Views first, then tables, then functions.
  for r in select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace
           where n.nspname = 'public' and c.relkind in ('v', 'm')
             and not exists (select 1 from pg_depend d where d.objid = c.oid and d.deptype = 'e') loop
    execute format('drop view if exists public.%I cascade', r.relname);
  end loop;
  for r in select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace
           where n.nspname = 'public' and c.relkind in ('r', 'p')
             and not exists (select 1 from pg_depend d where d.objid = c.oid and d.deptype = 'e') loop
    execute format('drop table if exists public.%I cascade', r.relname);
  end loop;
  for r in select p.oid::regprocedure as fn from pg_proc p join pg_namespace n on n.oid = p.pronamespace
           where n.nspname = 'public'
             and not exists (select 1 from pg_depend d where d.objid = p.oid and d.deptype = 'e') loop
    execute format('drop function if exists %s cascade', r.fn);
  end loop;
  for r in select t.typname from pg_type t join pg_namespace n on n.oid = t.typnamespace
           where n.nspname = 'public' and t.typtype in ('e', 'd')
             and not exists (select 1 from pg_depend d where d.objid = t.oid and d.deptype = 'e') loop
    execute format('drop type if exists public.%I cascade', r.typname);
  end loop;
end $$;

-- Storage rules the other script may have added for its own buckets (the buckets themselves can be
-- deleted under Storage in the dashboard; schema.sql makes its own bucket called "community").
do $$
declare r record;
begin
  for r in select policyname from pg_policies where schemaname = 'storage' and tablename = 'objects'
             and policyname not like 'community_images_%' loop
    execute format('drop policy if exists %I on storage.objects', r.policyname);
  end loop;
end $$;
