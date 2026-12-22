# CLAUDE.md — Renaissance Street

SPEC.md is the source of truth. This file is the guardrails. When in doubt, re-read SPEC.md;
if something here and SPEC.md disagree, stop and ask.

## What this is
A calm, finite, non-addictive home for artists. The feel matters as much as the function:
a quiet street fair, not a feed. Protect that in every decision.

## Golden rules (never violate, even if it seems convenient)
- NO infinite scroll. Everything paginates with explicit page numbers.
- NO autoplay, NO auto-advance, NO "up next", NO recommendation engine, NO engagement ranking.
- Nothing is public until a human approves it. Respect the review gate everywhere.
- Approved work is never auto-removed for editorial reasons. Removal is a manual, logged action.
- The Street honours its hours (rest 00:00–06:00 IST). The Artist Studio never rests.

## Money guardrails (hard limits)
- The platform NEVER routes, holds, or escrows funds.
- NEVER store card, bank, or account numbers. UPI IDs only, shown for direct payment.
- Artist UPI and platform UPI are separate display-only destinations (deep link + QR).
- Do NOT integrate a payment aggregator/gateway in v1. If a task seems to need one, stop and ask.
- Artist rupee amounts are never displayed anywhere. Supporter counts only.

## Content & safety
- Enforce the bright lines from the content policy at the review step.
- Sponsor cards are static image + link only. REJECT any creative with third-party trackers/scripts.
- Validate every upload (type, size). Serve video only through the CDN player.

## Tech conventions
- Java 21 + Spring Boot, PostgreSQL. Google OAuth only — no password auth, ever.
- Use DB migrations (Flyway or Liquibase). Don't hand-edit schema; add a migration.
- Secrets via environment/config, never committed. Runtime values (street hours) via `street_config`.
- Keep the data model close to SPEC §13; propose a migration + ask before adding tables/columns.
- REST endpoints resource-named; validate and sanitise all input; no PII in URLs.

## How to work
- Follow the build order in SPEC §15. One step at a time.
- After each step: write tests, run them, then STOP and summarise what you built for review
  before starting the next step.
- Small, focused commits. Do NOT add features outside SPEC §15/§17. If tempted, ask first.
- Required tests: review gate, street hours, pagination (prove no infinite scroll), sponsor-card
  placement (one per work).

## Never
- Add an audit-log "off" switch, autoplay, a recommendation/trending feature, or any engagement metric.
- Store financial numbers, bypass review, or weaken an auth/security control to make something work.
