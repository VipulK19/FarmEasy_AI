# Deployment guide

1. Follow SETUP_REQUIRED.md to create a staging Supabase project and configure SMS.
2. Review baseline and additive migrations, then apply them to staging using an authorized Supabase CLI session. Use the rollback-only SQL verification script with psql and ON_ERROR_STOP enabled.
3. Add GROQ_API_KEY to the staging function secrets, then deploy groq-advisory. Confirm access with an authenticated staging user.
4. Copy FarmEasy/local.properties.example entries into the ignored local.properties using the staging project's public values. From FarmEasy run .\gradlew.bat :app:assembleDebug. The APK is under app/build/outputs/apk/debug.
5. Verify OTP, onboarding, restart, profile editing, cross-account isolation, farm/crop CRUD and live advisory on an authorized device before distributing a build.

Production deployment requires passing the remaining release gates in IMPLEMENTATION_STATUS.md.
