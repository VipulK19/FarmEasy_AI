# Implementation status

| Feature | Status | Evidence or next gate |
|---|---|---|
| Audit and plan | Implemented | Repository audit, setup and prioritized plan added. |
| SMS sign-in and secure session | Blocked by External Configuration | Android and Auth API flow implemented. Enable staging SMS and verify delivery and restore. |
| Onboarding and manual region | Blocked by External Configuration | RLS migration, form and profile editing implemented. Validate on staging. |
| Farms and crops | Implemented | Cloud CRUD through PostgREST. Coordinate and crop-cycle workflows, persistent cache and sync remain. |
| Weather | In Progress | Home coordinate selection and in-process stale cache. Full forecast and durable cache remain. |
| Dashboard | In Progress | Uses account details and configured weather location. Several cards still need real sources. |
| AI advisory | Blocked by External Configuration | JWT-authenticated bounded proxy and database quota implemented. Staging and chat sessions remain. |
| Disease detection | In Progress | Bundled on-device pipeline. Cloud history and authorized image storage remain. |
| Soil/recommendations | In Progress | Local engine; source verification and DB integration remain. |
| Schemes, loans and dealers | Not Started | Verified catalog ingestion, administration and regional filters remain. |
| Marketplace and payments | Test mode | 15 demo farms and 60 produce listings in Supabase. Vivo bulk COD pickup, stock, notifications, Razorpay test captures and a processed full refund verified. Real seller onboarding, Route settlement and live payments remain unverified. See [setup](MARKETPLACE_SETUP.md). |
| Voice and UI localization | In Progress | Existing speech integration; translated UI and device verification remain. |
| Notifications and market prices | Not Started | Verified market data, scheduled reminders and push integration remain. |
| Administration and offline sync | Not Started | Server roles, account deletion, outbox, retries and conflict resolution remain. |
