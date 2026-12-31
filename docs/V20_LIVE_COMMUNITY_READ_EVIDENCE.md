# Live UUID Communities read compatibility — 31 Dec 2026

Scoped **anonymous public GET** probes are on isolated branch `dot/v20-community-read-probe`. They used the existing repository's configured **public anonymous/publishable key only**, refused redirect and service-role keys, bounded response/pagination, and logged aggregate counts or allowlisted schema error codes rather than any identifiers, credentials or post contents. No login, mutation, new auth credential, deleted/hidden post query or production database write.

| Probe | Observation |
|---|---|
| [52859992299](https://github.com/AadilGillani/xyperota/actions/runs/52859992299) | Directory GET HTTP200, 18 UUID IDs and no numeric IDs; 5 topics, 13 non-topic groups. Legacy room query with `removed=eq.false` returned HTTP400. |
| [52860237053](https://github.com/AadilGillani/xyperota/actions/runs/52860237053) | Zero-row field validation: id, community_id, title, body, created_at accepted. removed and image_paths missing (SQLSTATE 42703). No returned post content. |
| [52860414945](https://github.com/AadilGillani/xyperota/actions/runs/52860414945) | Zero-row field validation: is_deleted accepted; tested alternate moderation/hidden/status fields absent; known legacy post_feed projection rejected HTTP400. Column existence is not proof of complete moderation policy. |
| [52860683676](https://github.com/AadilGillani/xyperota/actions/runs/52860683676) | Directory HTTP200, 18 UUID groups (13 non-topic + 5 topics). Two scoped room metadata GETs with `community_id=eq.<room UUID>&is_deleted=eq.false` both HTTP200 and genuinely returned zero visible non-deleted rows. No IDs or contents logged; no hidden/deleted data requested. |

The app compatibility change in `479978ab` retains the stricter legacy removed filter first, then retries only PostgreSQL undefined-column error 42703 with the observed alternate `is_deleted=eq.false` filter, still exact UUID room scope, stable sort, limit30, same Supabase session and RLS. Each returned alternate row must explicitly contain Boolean false and same room ID. No secondary request when original row policy/auth is denied; no unfiltered fallback. Eight new pure fixtures cover empty success, mismatch, nondeleted validation, cross-room/deleted/unknown rejection and denial. Successful probe is separate from Android device acceptance, and verifies metadata query only, not display of a real nonempty room.

**Posting/media still blocked:** The live UUID deployment lacks legacy image_paths; no verified UUID publication capability, moderation/write policy or debug OAuth registration. Existing staged UUID contract must be reviewed against actual schema and authorized staging before deployment, not blindly applied. Do not expose ordinary-user posting or upload acceptance until a real scoped authenticated test verifies it. Private drafts remain available. A listed local catalog suggestion is not a verified server group. No production signer changes.


## Next authorized staging gate (not executed)

The project owner can inspect the actual database schema/policies via their authorized Supabase SQL editor using metadata-only queries below. Run against an approved staging clone if available; never send service-role key or DB credentials in chat. Redact unrelated policy literals if needed. The results identify whether to adapt the staged contract or write a new migration, not whether to bypass rules.

```sql
select table_name, column_name, data_type, is_nullable
from information_schema.columns
where table_schema = 'public'
  and table_name in ('communities','posts','profiles','community_members','post_images')
order by table_name, ordinal_position;

select schemaname, tablename, policyname, permissive, roles, cmd, qual, with_check
from pg_policies
where (schemaname = 'public' and tablename in ('communities','posts','profiles','community_members','post_images'))
   or (schemaname = 'storage' and tablename = 'objects')
order by schemaname, tablename, policyname;

select n.nspname, p.proname, pg_get_function_identity_arguments(p.oid) as args,
       p.prosecdef as security_definer
from pg_proc p join pg_namespace n on n.oid = p.pronamespace
where n.nspname = 'public'
  and p.proname in ('can_post','is_admin','ensure_device_community','admin_create_topic',
                    'xyper_uuid_room_capability','xyper_uuid_publish_post')
order by p.proname, args;
```

Review actual post state `is_deleted`, membership/rules/ban checks, storage bucket/path/MIME/size/ownership restrictions and account deletion behavior. A staged migration must preserve least privilege, require explicit authenticated session and room eligibility, validate exactly 0–4 prepared pictures, return an exact committed post ID, and test anonymous/member/banned/moderator/other-account allow-deny cases without production posts. Only then enable the matching app capability. Debug authentication requires registering the separate debug app package/cert and approved test account, not bypassing OAuth. 
