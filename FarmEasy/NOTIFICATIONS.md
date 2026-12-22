# FarmEasy notifications

The Android package is com.example.farmeasy. Put its Firebase Android client configuration in app/google-services.json on each build machine. The file is ignored by Git. Without it the build supports local checks and Supabase Realtime only. Never place sender credentials in Android.

## Delivery

- Signed-in users get three channels. Use Home → bell → settings to manage Android notification permissions. Tapping a system notification opens the account inbox. News opens a publisher, marketplace activity opens Shop and weather opens the forecast.
- Marketplace inserts use the existing market_notices recipient policy and trigger. Push contains only a sync hint. Android retrieves notices under the active session. Initial history is silent, with up to 100 notices on initial sync. The inbox retains up to 250 entries per on-device account.
- Home defaults to All, with independent English, Hindi and Marathi filters saved on this device. Profile language controls labels and dates. Neither setting restricts notifications.
- Cron checks all nine feeds every 15 minutes when there are active devices. The first successful read establishes each baseline. Multiple changes in one run send one news sync hint per device. Android reads up to ten headlines per feed with up to three downloads at once. Newer stories from the past day can alert. The tray keeps one news entry per language and the inbox keeps individual headlines. Android also checks feeds on a 30-minute cache interval. The first headline per source is saved silently.
- A persisted network job requests checks every 15 minutes subject to Android scheduling. Weather readings are checked at most hourly when successful. Rain, wind of at least 40 km/h or temperature of at least 40 °C can generate an observation once per six-hour time block. These are app thresholds, not official emergency alerts.
- Doze, network access, user-disabled channels and manufacturer battery policies affect delivery. A force-stop requires reopening the app. No live order or payment is needed for the inbox test.

## Hourly farming updates

- Apply hourly_farm_tips followed by round_the_clock_farm_tips. The existing news job checks every 15 minutes. An atomic claim selects the latest active device once per account per India-time hour, including overnight. Prior zero preferences remain off. Positive legacy values mean enabled. There is no daily cap.
- Firebase sends a slot number. The app rotates English, Hindi and Marathi starting in the profile language. It combines local profile details, time of day, seasonal templates and recent cached headlines with publisher links. Wording can recur. Seasonal prompts follow the Indian calendar and make no claims about measured weather.
- Android keeps one silent Farming updates tray entry. Users can mute it through Android notification settings. Background restrictions, lost connectivity and notification permissions affect delivery. Expired slots are skipped. News, order and weather alerts remain independent.
- FarmTipsDeviceTest with previewTips=true shows three temporary silent previews across simulated midnight on the connected device.

## Festival alerts

FestivalAlerts.kt uses the existing online Firebase reminder slot. Three days before at 17:00 IST and one day before at 18:00 IST it uses the two languages other than the profile language, cycling English → Hindi → Marathi. At 08:00 IST on the day it uses the profile language. Each replaces one routine prompt. It adds no alarm, new service, or offline replay. News, orders and weather keep their existing delivery paths. Android can defer or miss a slot.

Six fixed occasions repeat annually. Review the nine moving dates before 2028 and add a year to dated with tests. Missing years skip those observances. Eid follows the published calendar and can differ with local moon sightings.

Calendar references include the [2026 Maharashtra holidays](https://mmrda.maharashtra.gov.in/en/public-holidays), [2027 Maharashtra central office list](https://cdnbbsr.s3waas.gov.in/s3kv044adb27c0ec934609f40f047be970/uploads/2026/12/2026120382.pdf), [Farmers' Day](https://www.pib.gov.in/PressReleasePage.aspx?PRID=1683169), [Pola 2026](https://www.incredibleindia.gov.in/en/festivals-and-events/maharashtra/bail-pola), [Pola 2027](https://marathicalendar.in/festivals/pola/), [Pune Sankranti](https://www.drikpanchang.com/sankranti/makar-sankranti-date-time.html?geoname-id=1259229&year=2027) and [Akshaya Tritiya](https://www.drikpanchang.com/festivals/akshaya-tritiya/akshaya-tritiya-date-time.html?geoname-id=1259229&year=2027).

The onlineFestivalPreview device test requires previewTips=true, a validated connection and an FCM registration token. It posts and removes nine labeled local previews without changing system time, dispatching a broadcast or storing preview messages in the inbox.

## Deployment and sender renewal

1. Configure Firebase Cloud Messaging for the existing Android package. Keep the service account limited to Firebase Cloud Messaging API Admin.
2. For a new environment update the project URL in the farm_alerts migration, Firebase project and sender email in the farm-alerts function. Store the project legacy **anon** JWT in Supabase Vault under farm_alerts_anon_jwt for gateway validation. Never put a service-role credential in the scheduler.
3. Apply the farm_alerts and farm_sender_vault migrations in order. Deploy farm-alerts with gateway JWT verification enabled. The function consumes a short-lived random single-use job ticket before doing any work. Client roles have no permissions to read the key or claim jobs.
4. The sender uses Supabase Vault. On initial dispatch it generates a key pair and stores the private key as farm_fcm_sender. Upload only the public farm_fcm_certificate PEM to the dedicated Google service account. Alternatively the server accepts FCM_SERVICE_ACCOUNT_JSON as an Edge Function secret for the same dedicated account.
5. The certificate installed on 21 December 2026 expires on 21 December 2027. Rotate before expiry. One option is to set a new dedicated sender JSON in Edge Function secrets, confirm a test on a consenting device, then retire the old certificate. Do not delete unrelated Google keys.
6. Verify cron.job_run_details, delivery counts in pg_net responses, and Android notification channels. Never print raw Firebase registration tokens or private keys. FCM acceptance alone does not prove device display. Run AlertInboxTest with the Android instrumentation runner to check duplicate delivery, read state, persistence and clearing in a disposable database.
