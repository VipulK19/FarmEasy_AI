# Security

Android receives only a Supabase URL and publishable key. Refresh tokens are encrypted with an Android Keystore AES-GCM key in the no-backup directory. Only verified users can create or edit cloud profiles, and cloud farm and crop changes pass through RLS. The Groq credential belongs to the function environment. Bounded requests and a PostgreSQL quota limit advisory consumption.

Remaining release gates include staging RLS verification, provider abuse settings, SMS recovery and account deletion, privacy and consent review, private image storage validation, audit events, and payment webhook verification. Have the staging owner review permissions and external provider configuration before accepting real accounts.
