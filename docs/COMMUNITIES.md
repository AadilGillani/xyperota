# Communities: plan and feature list

A Reddit-style community for every phone, inside Turbo Enhancer.

## Inside Turbo Enhancer, not a separate app

- The app already knows the phone's codename, model and build, so it can open the right community,
  join it for you and fill in your build number on posts. A second app would have to read all that again.
- One install and one Play listing. A new app starts from zero users and needs its own review.
- People come to the app when an update arrives, which is exactly when they want to ask "is this
  build good?". The update screens can link straight to that build's reviews.
- The cost: Play treats the whole app as having user content, so the rules, reporting, blocking,
  moderation and account deletion below are required in both editions. They are built in.
- If Communities grow much bigger than the updater, the same backend can serve a separate app later
  without moving any data.

## What other apps do (Dec 2026)

- **Reddit:** communities you join, home feed, Hot / New / Top sorting, up and down votes, karma,
  threaded comments, flairs, pinned posts, saved posts, follow people, inbox, moderators, community
  rules, mod queue and log, report and block, polls, awards, chat, wiki.
- **Xiaomi Community (official, preinstalled on HyperOS):** news hub, circles for shared interests,
  built-in messenger, ROM downloads, fan clubs, a points system (check-in +10, comment +30, new
  topic +50), levels with profile frames, name colours and badges.
- **Tirin:** a general community app (create or join communities, discussions, advice). It was
  removed from Google Play on 21 Mar 2026 (last version 1.9.9). I couldn't confirm a link to the
  XiaomiUI or HyperOS Enhancer team from public pages.
- **MemeOS / HyperOS Enhancer:** an update and feature tool, no social features found.

## In this update (0.8)

- A community for every phone, made from the phone's codename the first time an owner signs in;
  13 phone and 5 topic communities to start (HyperOS, Help desk, Update news, Themes, Turbo Enhancer app).
- Your phone's community is joined for you; join or leave any other; a bell per community for
  alerts on every new post.
- Feeds: Joined, My phone, Popular; sort by Hot, New, Top week, Top all time; post search
  (also by build number); directory of all communities.
- Posts with title, text, a tag (Bug, Update, Battery, Camera…), the build number filled in from
  the phone, and up to 4 pictures (location data removed).
- **Update reviews:** a post type with a 1 to 5 star rating for a build. Each phone community shows
  how owners rate recent builds. This is the data the "safe to update" score needs.
- Threaded comments with replies, up and down votes on posts and comments, karma, edit, delete.
- Profiles with display name, bio, phone and karma; follow people; saved posts.
- Inbox for replies, follows, new posts and moderator actions, with phone notifications checked
  every 30 minutes.
- Sign-in with Google. Email code, username only, phone number and Apple are built and can be
  switched on (see COMMUNITIES_SETUP.md for what each needs).
- Safety (Google Play's rules for user content): rules accepted before the first post; report
  posts, comments and accounts with a reason; block people; posts hidden after 3 reports until a
  moderator checks; posting limits per hour; moderator tools (remove, restore, lock, pin, ban for
  1, 7, 30 days or for good, edit community rules, report queue, moderator log); admin tools (make
  moderators, new topic communities, ban everywhere); delete account in the app and a web page for it.
- Website: read-only pages for every community and post, plus the rules and deletion pages.

## Later

- Instant push notifications (needs Firebase Cloud Messaging and a small server function).
- Points, levels and badges like Xiaomi Community; daily check-in.
- Polls, cross-posting, post drafts, markdown and link previews.
- Direct messages and chat (needs stronger moderation first).
- Automatic filters for slurs and links (AutoMod-style), and picture checks.
- Translation of posts (Urdu, Hindi, Indonesian and more).
- "Is this build safe?" score on the update screens from the review ratings.
- Beta-tester sign-ups per phone and official-looking announcement posts by the admin.
