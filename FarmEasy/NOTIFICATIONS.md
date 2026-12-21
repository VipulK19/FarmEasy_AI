# FarmEasy notifications

The Android package is com.example.farmeasy. Put its Firebase Android client configuration in app/google-services.json on each build machine. The file is ignored by Git. Without it the build supports local checks and Supabase Realtime only. Never place sender credentials in Android.

## Delivery

- Signed-in users get three channels. Use Home → bell → settings to manage Android notification permissions. Tapping a system notification opens the account inbox. News opens a publisher, marketplace activity opens Shop and weather opens the forecast.
- Marketplace inserts use the existing market_notices recipient policy and trigger. Push contains only a sync hint. Android retrieves notices under the active session. Initial history is silent, with up to 100 notices on initial sync. The inbox retains up to 250 entries per on-device account.
- Cron checks RSS every 15 minutes for languages with active devices. The first successful read establishes a baseline. Android reads up to ten headlines per feed. Newer stories from the past day can alert, with one news tray entry shared between sources. Android also checks feeds on a 30-minute cache interval. The first headline per source is saved silently.
- A persisted network job requests checks every 15 minutes subject to Android scheduling. Weather readings are checked at most hourly when successful. Rain, wind of at least 40 km/h or temperature of at least 40 °C can generate an observation once per six-hour time block. These are app thresholds, not official emergency alerts.
- Doze, network access, user-disabled channels and manufacturer battery policies affect delivery. A force-stop requires reopening the app. No live order or payment is needed for the inbox test.

## Deployment and sender renewal

1. Configure Firebase Cloud Messaging for the existing Android package. Keep the service account limited to Firebase Cloud Messaging API Admin.
2. For a new environment update the project URL in the farm_alerts migration, Firebase project and sender email in the farm-alerts function. Store the project legacy **anon** JWT in Supabase Vault under farm_alerts_anon_jwt for gateway validation. Never put a service-role credential in the scheduler.
3. Apply the farm_alerts and farm_sender_vault migrations in order. Deploy farm-alerts with gateway JWT verification enabled. The function consumes a short-lived random single-use job ticket before doing any work. Client roles have no permissions to read the key or claim jobs.
4. The sender uses Supabase Vault. On initial dispatch it generates a key pair and stores the private key as farm_fcm_sender. Upload only the public farm_fcm_certificate PEM to the dedicated Google service account. Alternatively the server accepts FCM_SERVICE_ACCOUNT_JSON as an Edge Function secret for the same dedicated account.
5. The certificate installed on 21 December 2026 expires on 21 December 2027. Rotate before expiry. One option is to set a new dedicated sender JSON in Edge Function secrets, confirm a test on a consenting device, then retire the old certificate. Do not delete unrelated Google keys.
6. Verify cron.job_run_details, delivery counts in pg_net responses, and Android notification channels. Never print raw Firebase registration tokens or private keys. FCM acceptance alone does not prove device display. Run AlertInboxTest with the Android instrumentation runner to check duplicate delivery, read state, persistence and clearing in a disposable database.
