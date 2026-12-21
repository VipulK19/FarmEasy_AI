# FarmEasy marketplace setup

## Release status

This build is for test transactions only. Never dispatch goods against a test order. The app and function reject live keys. Test orders and COD orders affect the connected database. Keep pilot stock separate from production stock. Use a dedicated staging project before inviting customers.

The hosted project received the seven migrations and demo seed below via SQL transactions. They are not automatically recorded in the Supabase CLI migration history. Compare the remote schema and migration history before any database push. Do not reapply the files to an initialized project. The older public marketplace tables are unused. All seeded farms and stock are fictional.

## Supabase

1. Start with the existing FarmEasy Auth and verified farmer profile migrations. For a new environment apply the following files from FarmEasy/supabase/migrations in order using the SQL editor or the project's reviewed migration workflow.

   - `20261216131443_marketplace.sql` creates the private shop schema, the service-only command function, the public-read product photo bucket and a pg_cron job for unpaid orders.
   - `20261216132529_shop_indexes.sql` adds lookup indexes.
   - `20261216134150_direct_farms.sql` adds produce lots, pickup, bulk pricing, order notices and restricted settlement records. Ensure the supabase_realtime publication exists. The public market_notices table has a recipient-only read policy. Updates refresh while the marketplace is open and are also available in the Updates tab. There are no background push alerts.
   - `20261217063840_supplier_storefront.sql` adds private proof storage, application revisions and decisions, supplier notices, category photos and the service-only store command. Verify the supplier-proof bucket is private and no general Storage policy permits direct client access.
   - `20261217124547_shop_availability.sql` adds a signed-in read-only Realtime change feed containing a product UUID and revision only. Load stock and price from an authenticated snapshot. Inventory remains private.
   - `20261217125127_shop_support.sql` stores private requests and admin replies. Use Account → Help and support, or Get help on a specific order. Administrators can open Support inbox to answer. There is a limit of five open requests per customer. Set an appropriate retention policy before accepting real customer data.

   - `20261218051437_owned_demo_farms.sql` allows a demo seller to have an authenticated owner with the same UUID and delivers approval notices to that owner. Mark test applications as demo using a privileged database session before approval. Keep the required Demo • name prefix on resubmission. The existing Route guard excludes demo orders and demo sellers.

2. Keep shop outside exposed schemas. All shop tables have RLS enabled and intentionally have no client policies. Anonymous and authenticated clients have no direct table or RPC grants. Access goes through the Edge Function, which obtains the actor from Supabase Auth and uses a server-held service role for the restricted RPC. Never place the service role or any Razorpay secret in Gradle, the app, repository, screenshots or logs. Keep customer records out of public buckets. Product photographs are public. Removing a listing or image hides it in the store. Clean up obsolete storage objects separately.

3. Grant the first administrator to a verified, existing account using the SQL editor as project owner. Replace the placeholder with the verified Auth UUID. Check that exactly one row is returned. Sellers cannot approve themselves.

```sql
insert into shop.admins(uid)
select u.id from auth.users u join public.farmers f on f.id=u.id
where u.id='<VERIFIED_ADMIN_UUID>'::uuid and u.email_confirmed_at is not null
and u.deleted_at is null returning uid;
```

4. The function uses the injected SUPABASE_URL, SUPABASE_ANON_KEY and SUPABASE_SERVICE_ROLE_KEY. The Android local.properties file uses only the project URL and publishable key as documented in local.properties.example. Deploy from FarmEasy with an authenticated CLI.

```sh
supabase functions deploy marketplace --project-ref <PROJECT_REF> --no-verify-jwt
```

The gateway JWT check is disabled **only on this endpoint** because Razorpay cannot send a Supabase session. The function validates customer bearer tokens through Auth and requires a raw-body HMAC for webhooks. Never deploy this endpoint with the internal checks removed. Verify unsigned requests and forged signatures both return 401 after every deployment.

## Maharashtra demonstration store

Run `FarmEasy/supabase/seeds/maharashtra_farms.sql` in the staging SQL editor after the migrations. It provisions 15 demo seller profiles in nine districts and 60 lots with illustrative INR rates, sample harvest dates, grades, stock, wholesale tiers and delivery PINs. Stable IDs allow reruns. Dates reflect initial insertion. Original AI-generated reference illustrations are packaged only in the instrumentation APK under `FarmEasy/app/src/androidTest/assets/produce`. After installing the two APKs below, sign in as the staging admin and run `adb shell am instrument -w -e pilot seedPhotos -e class com.example.farmeasy.FarmPilotTest com.example.farmeasy.test/androidx.test.runner.AndroidJUnitRunner`. This replaces only the 36 numbered JPEGs in shop-images/produce. Rerun the seed SQL to migrate legacy Wikimedia references. The lot fragment is a unique database suffix removed before image loading. Category photos cover the six populated categories. The first product photo represents any new category. Images require network access on first load and do not depict actual lots.

Use Admin to manage demo farms, edit stock and fulfill orders. These 15 seed profiles have no Supabase Auth logins or shared passwords. They cannot receive transfers. For independent seller permission tests register a second verified account. Use Admin → Hide all demo farms before a real pilot. This suspends farms and archives listings while retaining transaction history. Use a clean database for production.

Search for Tomato, choose a single farm and enter the displayed bulk minimum in Cart. Select Restaurant and Farm pickup to test collection without sharing a home address. Pickup costs ₹0. Platform fees are ₹0. Prices are per displayed unit. A farm must explicitly allow cash for pickup. Home delivery uses the selected address and seller PIN coverage.

## Razorpay Test Mode

1. Sign in to [Razorpay Dashboard](https://dashboard.razorpay.com/) with merchant account access. Switch to Test Mode. Under Account & Settings, find API Keys and generate a test pair. See [API key management](https://razorpay.com/docs/payments/dashboard/account-settings/api-keys/). Keep the generated secret in a password manager.
2. Under Supabase Dashboard → Edge Functions → Secrets, save the following names and corresponding values individually. The webhook signing secret must be a separate high-entropy password.

| Name | Value |
| --- | --- |
| RAZORPAY_KEY_ID | rzp_test_<TEST_KEY_ID> |
| RAZORPAY_KEY_SECRET | <TEST_KEY_SECRET> |
| RAZORPAY_WEBHOOK_SECRET | <INDEPENDENT_RANDOM_WEBHOOK_SECRET> |

3. In the Razorpay test dashboard configure automatic capture. Add a test webhook pointing to `https://<PROJECT_REF>.supabase.co/functions/v1/marketplace` and use the same independent webhook password. Subscribe to `payment.captured`, `payment.failed`, `order.paid`, `refund.created`, `refund.processed` and `refund.failed`. Check delivery responses and enable failure notifications. See [webhook validation](https://razorpay.com/docs/webhooks/validate-test/).
4. Use [Razorpay Standard Checkout for Android](https://razorpay.com/docs/payments/payment-gateway/android-integration/standard/integration-steps/). The official SDK is pinned to 1.6.41. Available UPI, debit and credit cards, net banking and wallets depend on account enablement, checkout configuration, device and test support. No card numbers or UPI credentials enter FarmEasy. Only the public test key ID is delivered to Checkout.

## Optional Route sandbox

Leave RAZORPAY_ROUTE_TEST unset for the demo. After Route approval verify ownership of a genuine approved seller and their test linked account independently. Map the pair only from the privileged SQL editor and check that exactly one row was returned.

```sql
insert into shop.route_accounts(seller,linked)
select id,'acc_<TEST_LINKED_ACCOUNT_SUFFIX>' from shop.sellers
where id='<GENUINE_SELLER_UUID>'::uuid and status='approved' and not demo
returning seller;
```

Set the Edge secret `RAZORPAY_ROUTE_TEST=enabled` only after mapping. Admin can request a [Route transfer](https://razorpay.com/docs/api/payments/route/create-transfers-payments/) on eligible captured, delivered online orders after the seven-day return window. The transfer includes delivery proceeds less the platform fee. A retry reconciles the existing attempt. If no matching transfer is found after an interruption, investigate with the provider before any manual intervention. A transfer and a settled payout are distinct. COD is collected directly.

## Pilot workflow

Use separate verified accounts for admin, seller and buyer. Verify the business identity, agricultural product permissions, contact information and delivery arrangements independently before approving. Seller identity verification and carrier operations are manual.

1. Shop → Account → Sell on FarmEasy → choose Farmer or Supplier, complete the profile, upload one redacted supporting image and submit. Use sample proof only on staging. An independent admin opens Admin → Supplier applications, checks the account and private photo, and verifies the document before approval. Rejection requires a reason. Applicants can correct and resubmit from Seller. Decisions appear in Shop → Account → Updates. A suspended seller needs reinstatement by an independent admin. The admin cannot self-approve. Review links expire after 120 seconds. Restrict document retention and clean up superseded uploads under a reviewed retention policy before production. In Seller, add real catalog descriptions, units, prices, discounts, stock and public product photos. Delete listing archives it to preserve past order records.
2. In Delivery enter each exact serviceable six-digit Indian PIN, delivery fee and COD eligibility. Addresses are format-checked and matched against seller coverage. There is no independent postal address verification. Nearby sorting uses PIN eligibility followed by district and state, not GPS distance. Coupons are reusable fixed rupee reductions for 30 days.
3. Buyer → Shop → Add to cart → Addresses → Cart → Review bill & payment. Each order covers one seller. The server compares the current quote with the reviewed quote, locks inventory, validates stock and calculates in integer paise. COD confirms immediately only for eligible PINs. Online checkout reserves stock for 15 minutes. A unique request ID protects placement retries. A preparation lease and a fixed local order receipt guard gateway creation. Check Orders after any interruption. Do not start a second purchase if the first payment is unresolved.
4. After Checkout, the backend verifies the signature with the stored provider order ID and fetches the provider payment. Only a matching captured INR amount confirms. A verified webhook or Check payment status can reconcile a lost callback. Failed, cancelled and expired orders release inventory. Late or duplicate captures queue a full refund. The scheduled job releases expired holds every minute. Monitor cron.job_run_details and reconcile stale records with Razorpay if an upstream request is interrupted.
5. Seller → Fulfillment → Accept → Pack → Mark ready for pickup or ship with carrier and tracking number → Confirm delivery. For COD confirm actual collection first. Customers see transaction references and the tracking timeline under Orders. Reviews require delivery. Returns are whole-order requests. Sellers approve or reject and record receipt before restocking. Use Process or check full refund to submit a queued online refund. The function checks for existing provider refunds and claims the full refund once under a database lock. Retries reconcile against Razorpay. Explicit validation or insufficient funds rejections can be retried after correction. Check the available test balance before attempting a full refund. If the claim is pending without a matching provider record, review the payment in Razorpay before taking manual action. A timeout can leave this state. Never clear a claim blindly. A failed provider refund needs merchant review. Admin records COD repayment only after an external repayment with a reference. Transaction records are receipts for testing, not tax invoices.

## Verification

From the repository root with Node 24+ and an Android SDK configured, run the isolated PostgreSQL and mocked provider tests. The fixture database lives in memory.

```sh
npm install --prefix FarmEasy/build/shop-test --ignore-scripts @electric-sql/pglite@0.3.14
node FarmEasy/supabase/tests/marketplace.mjs
node --test FarmEasy/supabase/tests/marketplace_payments.mjs
cd FarmEasy
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class com.example.farmeasy.StoreLayoutTest com.example.farmeasy.test/androidx.test.runner.AndroidJUnitRunner
```

On a signed-in test account with demo farms visible, add a read-only check using `adb shell am instrument -w -e signedInUi true -e class com.example.farmeasy.ShopUiTest com.example.farmeasy.test/androidx.test.runner.AndroidJUnitRunner`.

For opt-in device testing use `adb shell am instrument -w -e pilot read -e class com.example.farmeasy.FarmPilotTest com.example.farmeasy.test/androidx.test.runner.AndroidJUnitRunner`. On staging with an empty cart, replacing read with cod places and delivers a bulk demo order as admin. The gatewayCheck mode creates and aborts an unpaid sandbox order to verify stock release. The payment mode creates a retail test reservation and verifies gateway order reuse. Complete it from Orders → Resume test payment. Use status, cancel or refund with `-e pilotOrder <DEMO_ORDER_UUID>` for that order. These tests persist changes.

Shop replaces the former AI Advisor bottom tab. Services → AI Kisan Advisor retains the assistant. Shop → Orders opens compact order history. Track & view shows server events, receipt, cancellation and return options. Admin or Seller → Fulfillment and transactions opens the processing queue.

For the optional signed-in UI checkout use the ShopUiTest command above with `-e checkout demo32`. This **creates a real sandbox reservation** only on the demo tomato lot and requires an empty cart. The tester must complete Razorpay’s mock bank success screen within four minutes. Never use real payment credentials. The separate FarmPilotTest mode `fulfill` requires the exact `pilotOrder` UUID of a captured ₹32 demo pickup owned by the signed-in admin. It persists all four demo fulfillment events. Never use either command against production.

The optional MarketAuditTest modes use a signed-in staging phone. Seller mode opens the demo dashboard without creating products. Admin mode captures UI previews and temporarily adds a single sample tomato to an empty cart for a pickup quote. Review mode approves only the named Kolhapur demo application and must be run only for an authorized test enrollment. Never use real documents for these tests.

The December 2026 staging pilot verified a ₹580 bulk COD pickup, two ₹32 Test Mode captures, duplicate checkout reuse, cancellation, a processed full refund and foreground order updates on a Vivo. One confirmed ₹32 demo order was retained for testing. No live payments or Route payouts were made.

Before release, repeat sandbox captures and test declines, cancellations, retry, abandoned sessions, webhook redelivery and out-of-order events, simultaneous last-unit checkouts, late payments, refund failures, COD collection and returns. Confirm stock, order status, settlement and customer isolation with different accounts on two devices. Reconcile provider and database totals. Verify image uploads, PIN coverage and delivery operations with real sellers. Test production signing and release builds. No automated test substitutes for merchant onboarding.

## Production gates

Do not install live secrets into this deployment. Live release needs a separate reviewed configuration and data migration, test-data isolation, merchant activation, appropriate marketplace settlement arrangements for independent sellers, seller onboarding, policies for taxes, returns, privacy, delivery, product compliance, and operations for disputed payments. Route is admin-initiated and sandbox-only. Add rate limits, monitoring, database backups, paginated catalog and order queries, scheduled payment reconciliation and operational alerts before scaling. Revisit storage retention and public image moderation before broad seller onboarding.
