# Renaissance Street — v1 Build Handoff (Web)

## 0. Principles (honour throughout)
- A calm, FINITE, non-addictive home for artists treated unfairly by algorithmic platforms.
- Human review before anything is public. Approved = permanent for editorial reasons.
- NO recommendation feed, NO infinite scroll, NO autoplay, NO "up next".
- Money NEVER passes through the platform (the platform's own UPI is the platform's own account).
- Favour correctness, security and clarity over feature count. Write tests as you go.

## 1. Scope of v1
- Web only, responsive. Native apps later.
- Content: video, HOSTED on a neutral CDN (Bunny.net Stream) that transcodes and streams it.
  Artists upload in the Studio; the platform stores metadata + the CDN video id and plays it
  in the platform's OWN branded player.
- One account per person; two entrances after login: Enter the Street / Artist Studio.

## 2. Tech stack (suggested)
- Backend: Java 21 + Spring Boot (REST). DB: PostgreSQL.
- Auth: Google OAuth 2.0 ("Sign in with Google"), Spring Security OAuth2. No passwords stored.
- Video: Bunny.net Stream (upload → transcode → adaptive HLS), played via Video.js/Plyr in the
  platform's own player.
- Frontend: light SSR or SPA. Deploy: single container + managed Postgres.

## 3. Accounts & roles
- One account per Google identity. A user can be Visitor, Artist (has a gallery), or both.
- "Become an artist" creates a gallery. New artists with NO YouTube history are fully supported;
  a YouTube handle is an OPTIONAL alias, never required.
- Artist Studio is reachable only when the account has a gallery.

## 4. Two entrances (post-login home)
- Choice screen: [ Enter the Street ] | [ Artist Studio ].

## 5. The Street (audience experience)
Framed like a book/street fair — galleries are "stalls". Two ways in:
  1. WALK THE STREET — galleries arrangeable by Alphabetical (default) or Category.
     FINITE, paginated (e.g. 24/page) with explicit page numbers. NOT infinite scroll.
  2. GO DIRECTLY — search by username OR old YouTube handle → that gallery.
- Gallery page: name, bio, finite list of works, "Support" (UPI), supporter count, the work's
  single sponsor card.
- Watching a work: the platform's own player. No autoplay, no auto-advance, no recommendations.
- UI: generous spacing, one thing at a time, a personal sense of walking.

## 6. Finite & non-addictive rules (enforce in code)
- No infinite scroll anywhere; always explicit pagination.
- No autoplay; no auto-advance. No algorithmic ranking (alphabetical/category/search only).
- Daily rest window (§7).

## 7. Street hours (daily rest)
- Street rests daily 00:00–06:00 IST; open 06:00–24:00 IST.
- During rest: audience browse + playback disabled; "The Street is resting — back at 6am" screen.
- Artist Studio stays OPEN 24/7. Timezone fixed to IST for v1.
- Implement via a server-side check reading `street_config` (open, close, timezone); no redeploy to change.

## 8. Artist Studio (open 24/7)
- Manage gallery: name, username (unique), bio, optional YouTube-handle alias, UPI ID.
- Add a work: upload file → Bunny.net Stream → store the returned CDN video id; fields: title,
  length (minutes), REQUIRED context & intended-impact for sensitive themes.
- Submit for review → status pending; the uploaded file is part of what the reviewer sees.
- Pick ONE sponsor card per work from the approved pool.
- See own supporter count (This month / Monthly across the year / Lifetime). Rupee amounts never shown.

## 9. Review gate (admin/moderator)
- Queue of pending works (context notes + the file).
- Approve (→ public, editorially permanent) or Send Feedback (→ status feedback + note).
- Store approved_at + policy_version. Policy changes NEVER apply retroactively to approved works.
- External legal takedown = a SEPARATE admin action: record complainant + reason, notify artist.
- Append-only admin audit log; no way to disable it.

## 10. Money (NO funds through the platform)
- Each gallery stores the artist's OWN UPI ID; "Support <artist>" opens a UPI payment
  (upi:// deep link + QR) to the artist's VPA. Platform NEVER receives these funds.
- "Support Renaissance Street" page shows the platform's OWN UPI ID.
- Supporter count: raw UPI gives no callback → increment via an honest "I supported" tap,
  TIMESTAMPED, labelled community-reported. (v2: provider links for verified amounts.)
- Store NO card/bank numbers. Do NOT route or hold money → keeps the platform out of RBI
  payment-aggregator scope. Confirm with a payments lawyer.

## 11. Curated ads → sponsor cards (platform revenue)
- Sponsor application (image, destination URL, category, contact).
- Automated pre-checks: URL safety/reachability, format/size, tracker detection (REJECT),
  keyword screen vs policy.
- Weekly admin review batch → sponsor pool (tagged by category).
- Artists pick ONE sponsor card per work. Shown as a static image + link beside the work (a plaque).
  NEVER interrupts playback. No in-stream/timed ads, no skip timers, no tracking scripts.

## 12. Transparency dashboard
- PLATFORM earnings shown openly: sponsor-ad income + direct UPI support (both admin-maintained
  from the platform's own records).
- PER ARTIST: supporter COUNT only — no rupee figures — with a dropdown:
  This month / Monthly across the year / Lifetime.

## 13. Data model (starter)
- users(id, google_sub, email, display_name, is_admin, created_at)
- artists(id, user_id, gallery_name, username UNIQUE, youtube_handle NULLABLE, youtube_handle_checked_at, bio, upi_id, created_at)
- works(id, artist_id, title, length_minutes, cdn_video_id, context_note,
        status[draft|pending|approved|feedback], reviewer_note, policy_version, approved_at, created_at)
- reviews(id, work_id, reviewer_id, action, note, created_at)
- sponsors(id, name, contact, status, created_at)
- ads(id, sponsor_id, image_url, dest_url, category, status[pending|approved|rejected], reason)
- ad_placements(id, ad_id, work_id)   -- one per work
- supporter_taps(id, artist_id, created_at)   -- timestamped; counts derived by period
- platform_earnings(id, source[ad|upi], amount, note, occurred_on)   -- admin-maintained
- street_config(id, open_time, close_time, timezone)
- policy_versions(id, version, effective_from)
- legal_actions(id, work_id, complainant, reason, created_at, resolution)
- admin_audit(id, actor_id, action, target, created_at)

## 14. Security & privacy
- Google OAuth only; no passwords. No PII in URLs; decline non-essential cookies; minimal data.
- Rate-limit submissions and support taps. Validate uploads (type/size); serve video via the CDN only.
- Sanitize sponsor image/links; no third-party scripts on cards.
- Admin routes behind role + audit log.

## 15. Build order (ship + test each before the next)
1. Google OAuth + accounts + two-entrance home.
2. Artist gallery CRUD + upload work to Bunny.net + submit for review.
3. Admin review queue + approve/feedback + audit log.
4. The Street: browse (alphabetical/category, paginated) + search + gallery page + own player.
5. UPI support (artist + platform) + timestamped supporter taps.
6. Street hours (config + enforcement + rest screen).
7. Sponsor application + pre-checks + weekly review + one sponsor card per work.
8. Transparency dashboard.
Tests each step: unit + integration/e2e for the review gate, street hours, pagination (no infinite
scroll), and sponsor-card placement.

## 16. OUT of scope for v1
Native apps, artist payouts/salaries, verified earnings amounts, recommendation engine,
comments/social feed, in-stream/timed video ads.

## 17. Confirmed decisions (build to these)
- Rest 00:00–06:00 IST; Studio open 24/7.
- Video on Bunny.net Stream; platform's own player.
- Ads = ONE sponsor card per work (static, non-interrupting).
- Artist rupee earnings never displayed; supporter count only (This month / Monthly / Lifetime).
- Platform dashboard = ad income + platform-UPI income.
- Payments: artist UPI direct + platform UPI direct; no funds through the platform.

## 18. Needs your lawyer / your input
- Grievance Officer name, email, takedown timelines (India IT Rules 2021).
- Indemnity wording (artist rights warranty). UPI pass-through confirmation (RBI scope).
- Final content-policy sign-off.
