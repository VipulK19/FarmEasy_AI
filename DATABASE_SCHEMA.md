# Database schema

The original migration defines farmers, farms, crops, disease analyses, soil assessments, marketplace products and orders. New migrations extend that schema.

- A user in auth.users owns one farmers row. Profile updates run through save_my_profile, deriving the UUID and verified phone from Supabase Auth.
- A farmer owns farms, and each farm owns crops. The crop update policy checks both the original and resulting parent ownership.
- Disease analyses retain their existing ownership model and can now represent root cause independently of symptoms.
- Client writes to orders are revoked pending transactional checkout.
- Advisory quota holds one counter row per account and atomically permits at most 20 requests per UTC hour window.

Storage, sellers, payments, shipping, chats and verified catalogs still need their production migrations. Run the rollback-only SQL regression in FarmEasy/supabase/tests against an isolated database.
