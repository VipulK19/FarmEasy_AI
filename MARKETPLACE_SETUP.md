# FarmEasy marketplace setup

## Release status

This build is for test transactions only. Never dispatch goods against a test order. The app and function reject live keys. Test orders and COD orders affect the connected database. Keep pilot stock separate from production stock. Use a dedicated staging project before inviting customers.

The hosted project received the two SQL files below via SQL transactions. They are not automatically recorded in the Supabase CLI migration history. Compare the remote schema and migration history before any database push. Do not reapply the files to an initialized project. The older public marketplace tables are unused. No sample sellers, delivery promises or stock are provisioned.

## Supabase

1. Start with the existing FarmEasy Auth and verified farmer profile migrations. For a new environment apply the following files from FarmEasy/supabase/migrations in order using the SQL editor or the project's reviewed migration workflow.

   - `20261216131443_marketplace.sql` creates the private shop schema, the service-only command function, the public-read product photo bucket and a pg_cron job for unpaid orders.
   - `20261216132529_shop_indexes.sql` adds lookup indexes.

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

## Pilot workflow

Use separate verified accounts for admin, seller and buyer. Verify the business identity, agricultural product permissions, contact information and delivery arrangements independently before approving. Seller identity verification and carrier operations are manual.

1. Seller → Apply to sell. Admin → compare the seller UUID with the verified account, then approve. In Seller, add real catalog descriptions, units, prices, discounts, stock and public product photos. Delete listing archives it to preserve past order records.
2. In Delivery enter each exact serviceable six-digit Indian PIN, delivery fee and COD eligibility. Addresses are format-checked and matched against seller coverage. There is no independent postal address verification. Nearby sorting uses PIN eligibility followed by district and state, not GPS distance. Coupons are reusable fixed rupee reductions for 30 days.
3. Buyer → Shop → Add to cart → Addresses → Cart → Check price and delivery. Each order covers one seller. The server compares the current quote with the reviewed quote, locks inventory, validates stock and calculates in integer paise. COD confirms immediately only for eligible PINs. Online checkout reserves stock for 15 minutes. A unique request ID protects placement retries. A preparation lease and a fixed local order receipt guard gateway creation. Check Orders after any interruption. Do not start a second purchase if the first payment is unresolved.
4. After Checkout, the backend verifies the signature with the stored provider order ID and fetches the provider payment. Only a matching captured INR amount confirms. A verified webhook or Check payment status can reconcile a lost callback. Failed, cancelled and expired orders release inventory. Late or duplicate captures queue a full refund. The scheduled job releases expired holds every minute. Monitor cron.job_run_details and reconcile stale records with Razorpay if an upstream request is interrupted.
5. Seller → Fulfillment → Pack → Ship with carrier and tracking number → Confirm delivery. For COD confirm actual collection first. Customers see transaction references and the tracking timeline under Orders. Reviews require delivery. Returns are whole-order requests. Sellers approve or reject and record receipt before restocking. Use Process or check full refund to submit a queued online refund. The function uses the stored refund UUID for X-Refund-Idempotency, then checks the provider status. A failed provider refund needs merchant review. Admin records COD repayment only after an external repayment with a reference. Transaction records are receipts for testing, not tax invoices.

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

On a signed-in test account with empty cart and orders, add a read-only check using `adb shell am instrument -w -e signedInUi true -e class com.example.farmeasy.ShopUiTest com.example.farmeasy.test/androidx.test.runner.AndroidJUnitRunner`.

Before release, run genuine sandbox captures, declines, cancellations, retry, abandoned sessions, webhook redelivery and out-of-order events, simultaneous last-unit checkouts, late payments, refund failures, COD collection and returns. Confirm stock, order status, settlement and customer isolation with different accounts on two devices. Reconcile provider and database totals. Verify image uploads, PIN coverage and delivery operations with real sellers. Test production signing and release builds. No automated test substitutes for merchant onboarding.

## Production gates

Do not install live secrets into this deployment. Live release needs a separate reviewed configuration and data migration, test-data isolation, merchant activation, appropriate marketplace settlement arrangements for independent sellers, seller onboarding, policies for taxes, returns, privacy, delivery, product compliance, and operations for disputed payments. The current flow uses one merchant account and has no automated seller payouts. Add rate limits, monitoring, database backups, paginated catalog and order queries, scheduled payment reconciliation and operational alerts before scaling. Revisit storage retention and public image moderation before broad seller onboarding.
