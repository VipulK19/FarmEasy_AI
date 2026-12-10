# Feature audit

Baseline: f12c216. Source reviewed under FarmEasy/app, FarmEasy/ml and FarmEasy/supabase.

| Feature | Baseline | Acceptance |
|---|---|---|
| Authentication | Dashboard starts as a demo farmer. Password failure can become a demo success. No token lifecycle. | Real SMS verification, rotating secure session, logout and tested account isolation. |
| Onboarding/profile | Local state, invented location defaults, no cloud profile writes. | Verified phone, editable persisted profile and region, optional agricultural details and account deletion. |
| Region | Ad hoc location fields and Pune presets. | Shared persisted home region, separate active farm and delivery locations, validated GPS and directory lookup. |
| Dashboard/navigation | Screens exist, several cards consume static, local or fallback data. | Account-scoped aggregates with correct links and explicit loading, offline and empty states. |
| Farms/crops | SQLite CRUD and sample seeding. | Owner-scoped cloud CRUD, activities/cycles and resumable offline sync. |
| Weather | Open-Meteo client and forecast UI, hardcoded coordinates and fallback readings. | Selected coordinates, full forecast, stale-cache timestamps and source-backed warnings. |
| Chat/advisory | Direct Groq secret and optional proxy, local single history and offline canned text. | Authenticated secret-bearing proxy, rate controls, regional context and cloud sessions. |
| Disease | Real on-device models, photos and scores, local history, cloud upload absent. | Device regression checks, private uploads and synchronized history. |
| Soil/recommendations | Rules and local reports, sample suggestions, no validated regional calibration. | Documented rules and units, persisted reports and verified agronomic inputs. |
| Schemes/loans | Static catalogs. | Verified sourced records, filters and bookmarks, official redirects, loan comparison. |
| Dealers | Static fixtures and local distance filter. | Actual sourced records, PostGIS radius lookup, map and verification metadata. |
| Marketplace | Static products, SQLite cart, in-memory simulated orders. | Authenticated sellers and catalog, transactional inventory/checkout, payment sandbox, order tracking and reviews. |
| Voice/localization | Android speech/TTS integration, English strings across modules. | Tested permission/error paths and English/Hindi/Marathi UI resources. |
| Notifications | Seeded local messages and read state. | Real events, persisted preferences, reminders, notification routing and push registration. |
| Market prices | Absent. | Verified source and reporting date, where authorized data exists. |
| Administration | Absent. | Server-enforced roles, moderation/catalog updates and audit logs. |
| Offline | SQLite and preferences, no outbox or conflict protocol. | Per-account cache and retryable idempotent synchronization. |
| Security | Partial RLS, missing crop update, client-authored orders, no storage policies applied by migrations. | Tested ownership, validated private uploads, secret manager, privacy and deletion. |
| Build and QA | Gradle and JVM/Android tests present. Device and provider E2E pending. | Build, lint, instrumentation, RLS and live/sandbox workflow evidence. |
