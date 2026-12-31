-- Staged review migration only. Do not run on production until the owner reviews the live schema.
-- Compatible only when public.communities supports server-generated IDs and the checked topic insert.
-- No policy, grants, role, existing data or account changes.
begin;
do $$
begin
  if not exists (select 1 from information_schema.columns
                 where table_schema='public' and table_name='communities'
                   and column_name='id' and (is_identity='YES' or column_default is not null))
     or not exists (select 1 from pg_class c join pg_namespace n on c.relnamespace=n.oid
                    where n.nspname='public' and c.relname='communities' and c.relrowsecurity)
  then raise exception 'Unexpected community ID or disabled RLS; review deployment first';
  end if;
end $$;
insert into public.communities (slug, kind, name, description) values
  ('android-17','topic','Android 17','Discuss Android 17 experiences and device compatibility. Eligibility varies by model and region.'),
  ('android-16','topic','Android 16','Discuss Android 16 experiences and device compatibility. Eligibility varies by model and region.'),
  ('android-15','topic','Android 15','Discuss Android 15 experiences and device compatibility. Eligibility varies by model and region.'),
  ('android-14','topic','Android 14','Discuss Android 14 experiences and device compatibility. Eligibility varies by model and region.'),
  ('android-13','topic','Android 13','Discuss Android 13 experiences and device compatibility. Eligibility varies by model and region.'),
  ('android-12','topic','Android 12','Discuss Android 12 experiences and device compatibility. Eligibility varies by model and region.'),
  ('android-11','topic','Android 11','Discuss Android 11 experiences and device compatibility. Eligibility varies by model and region.'),
  ('android-10','topic','Android 10','Discuss Android 10 experiences and device compatibility. Eligibility varies by model and region.'),
  ('android-9','topic','Android 9','Discuss Android 9 experiences and device compatibility. Eligibility varies by model and region.'),
  ('android-8','topic','Android 8','Discuss Android 8 experiences and device compatibility. Eligibility varies by model and region.'),
  ('hyperos-4','topic','HyperOS 4','Discuss HyperOS 4 builds, features and updates. A topic does not establish update eligibility.'),
  ('hyperos-3','topic','HyperOS 3','Discuss HyperOS 3 builds, features and updates. A topic does not establish update eligibility.'),
  ('hyperos-2','topic','HyperOS 2','Discuss HyperOS 2 builds, features and updates. A topic does not establish update eligibility.'),
  ('hyperos-1','topic','HyperOS 1','Discuss HyperOS 1 builds, features and updates. A topic does not establish update eligibility.'),
  ('miui-legacy','topic','MIUI legacy','Discuss older MIUI builds and device-specific experiences.'),
  ('photography','topic','Photography & camera','Device photography and camera behaviour.'),
  ('battery-health','topic','Battery & charging','Battery performance and charging reports.'),
  ('performance','topic','Performance','Apps, benchmarks and performance discussion.'),
  ('security-privacy','topic','Security & privacy','Privacy and security discussions.'),
  ('accessibility','topic','Accessibility','Accessible experiences and feedback.'),
  ('developer-tools','topic','Developer tools','App development and diagnostics.'),
  ('feature-requests','topic','Feature requests','Proposals for XyperOTA improvements.'),
  ('app-updates','topic','Apps & updates','App update experiences and questions.')
on conflict (slug) do nothing;
commit;
