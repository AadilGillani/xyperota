# Community reports: setup (free)

Reports are off until you connect your own Supabase project. Nothing is sent anywhere before that.

1. Create a free project at supabase.com (your own account).
2. In the SQL editor, run:

```sql
create table public.reports (
  id bigint generated always as identity primary key,
  created_at timestamptz not null default now(),
  package_name text not null check (char_length(package_name) between 3 and 200),
  version_name text check (char_length(version_name) <= 64),
  version_code bigint not null,
  kind text not null check (kind in ('WONT_INSTALL','CRASHES','BROKEN_FEATURE','BATTERY','OTHER','WORKS_FINE')),
  message text check (char_length(message) <= 500),
  device text check (char_length(device) <= 64),
  rom text check (char_length(rom) <= 64)
);
create index reports_pkg_ver on public.reports (package_name, version_code);

alter table public.reports enable row level security;
-- Anyone can read and add reports. Nobody can edit or delete them from the app.
create policy "read reports" on public.reports for select using (true);
create policy "add reports" on public.reports for insert with check (true);
```

3. Copy the project URL and the **anon** public key into
   `app/src/main/java/com/aadil/novaupdater/data/Reports.kt` (`ReportsConfig`).
   The anon key is meant to ship in apps; row level security protects the table.
   Never put the service_role key in the app.

Notes
- Free projects pause after a period with no activity; the app keeps working without reports when that happens.
- Before going public, add spam protection (rate limit per device, moderation view). This is on the roadmap.
