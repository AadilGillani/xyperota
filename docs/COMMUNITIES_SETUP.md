# Communities: setup steps for the owner

The app code and database are ready. These steps make the accounts and keys, so they are done by
you, in your own name. Nobody else needs your passwords. Two values from step 3 and one from step 4
are public (they are meant to sit inside the app); everything marked **secret** stays only in the
Supabase or Google dashboard.

Time: about 30 minutes. Cost: free (Supabase free plan, Google Cloud free).

## 1. Make the Supabase project

1. Go to https://supabase.com and sign up (signing up with your GitHub account is easiest).
2. **New project**. Name: `turbo-enhancer`. Region: **South Asia (Mumbai)**, the closest to Pakistan.
3. It asks for a **database password**. Press *Generate*, save it in your password manager, and don't
   share it with anyone (it's **secret**; the app never needs it).
4. Wait about 2 minutes for the project to start.

Free plan limits (Dec 2026): 500 MB database, 1 GB pictures, 50,000 monthly users, 5 GB traffic.
A free project **pauses after 7 days with no activity**; normal use by the app keeps it awake.

## 2. Load the database

1. In the project, open **SQL Editor > New query**.
2. Open `backend/supabase/schema.sql` from this repository, copy all of it, paste it in, press **Run**.
   It should end with "Success. No rows returned". It's safe to run again after updates.

**If a different Communities script was run first** (for example one with a "system profile",
or buckets called avatars, community-media and post-media), run `backend/supabase/reset_public.sql`
first, then `schema.sql` as one whole query. The reset deletes only tables, views and functions in
the public schema of an empty project; sign-in accounts and stored files stay.

This makes every table, the security rules, the picture bucket and the starting communities
(5 topics and 13 phones; any other phone gets its community the first time an owner signs in).

## 3. Copy the two public values

Open **Project Settings > API Keys** (older dashboards: **Settings > API**) and copy:

- **Project URL**, like `https://abcdxyz.supabase.co`
- **Publishable key** (older dashboards call it the **anon public** key)

Put them in `gradle.properties`:

```
community.url=https://abcdxyz.supabase.co
community.key=sb_publishable_...
```

(Or send them to Claude to put in.) **Never** copy the `service_role` / **secret** key anywhere.

## 4. Google sign-in

### 4a. Google Cloud

1. Go to https://console.cloud.google.com and make a project called `XyperOTA`.
2. **Google Auth Platform > Branding** (or **APIs & Services > OAuth consent screen**): app name
   `XyperOTA`, your support email, audience **External**. Add the privacy page
   `https://xyperota.com/privacy.html`. Publish the app when it asks (only basic profile and
   email are used, so no review is needed).
3. **Clients > Create client**, type **Web application**, name `Supabase`.
   Under *Authorized redirect URIs* add `https://YOUR-PROJECT.supabase.co/auth/v1/callback`
   (your Project URL from step 3 plus `/auth/v1/callback`). Create it. Copy the **Client ID**
   (public) and the **Client secret** (**secret**).
4. **Create client** again, type **Android**:
   - Package name `com.aadil.turboenhancer.full`, SHA-1
     `C5:AD:75:F3:0D:55:B9:C3:B1:93:CB:94:BA:C6:E7:E3:E8:C2:8E:D9` (the GitHub test-build key).
   - One more Android client with package `com.aadil.turboenhancer` and the same SHA-1.
   - When the app goes on Google Play, add a third with the SHA-1 that Play Console shows under
     *Test and release > App integrity > App signing key*.

### 4b. Supabase

1. **Authentication > Sign In / Providers > Google**: turn it on.
2. *Client IDs*: paste the **Web** client ID. *Client secret*: paste the Web client secret.
3. Leave *Skip nonce checks* **off** (the app sends a nonce). Save.

### 4c. The app

```
community.googleClientId=1234567890-xxxx.apps.googleusercontent.com
```

(The Web client ID, not the Android one.)

## 5. Allowed return addresses

**Authentication > URL Configuration > Redirect URLs**, add:

```
com.aadil.turboenhancer.full://auth
com.aadil.turboenhancer://auth
```

## 6. Make yourself the admin

1. Install the new build, open **Community**, sign in with Google and pick your username.
2. In Supabase **SQL Editor**, run (with your username):

```sql
update public.profiles set role = 'admin' where username = 'YOUR_USERNAME';
```

Now **Mod tools** shows in the app: open reports, remove or keep, bans, the moderator log, and an
Admin tab to make moderators and new topic communities.

## Optional sign-in methods (later)

| Method | What it needs | Turn on in the app |
|---|---|---|
| Email code | Supabase's built-in email only sends to your own team's addresses. Add free SMTP (for example Resend or Brevo) in **Authentication > Emails > SMTP Settings**, then in **Emails > Templates > Magic link** add the line `Your code: {{ .Token }}` | `community.email=true` |
| Username only | **Authentication > Sign In / Providers > Allow anonymous sign-ins**. Turning on CAPTCHA (**Attack Protection**) is wise first. Such accounts live on one phone until an email is added; they can post 3 times an hour | `community.anonymous=true` |
| Phone number | An SMS provider in **Sign In / Providers > Phone** (Twilio, MessageBird, Vonage or Textlocal). Every text costs money | `community.phone=true` |
| Apple | Apple Developer Program (US$99 a year), a Services ID and key, then **Providers > Apple** | `community.apple=true` |

## What's private and what's public

- Public: usernames, display names, bios, phone model, karma, posts, comments, pictures, who
  follows whom, community memberships.
- Private: email and phone number (only in Supabase Auth, never shown), votes, saved posts,
  blocks, reports (only moderators see them), notifications.
- Pictures are shrunk and re-saved before upload, which removes location and camera data.
- Deleting an account in the app deletes the account, profile, posts, comments, votes, follows,
  pictures and notifications. Google Play also needs a web address for deletion requests:
  `https://xyperota.com/community/delete-account.html`.
