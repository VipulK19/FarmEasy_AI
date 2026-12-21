# FarmEasy security controls

## Deployment order

1. Apply the existing marketplace migrations and then `20261220074512_security_controls.sql`. Check existing unit labels and thresholds before applying in another environment. The migration rejects unsupported data instead of silently converting existing listings.
2. Deploy the complete Supabase function directories including shared modules. Keep JWT verification on for crop-report and groq-advisory. The marketplace validates the Razorpay webhook signature on raw bytes and checks ordinary requests with Auth. Keep Razorpay and Route in Test Mode. Never include backend credentials in the APK.
3. Roll out the Android update. Use `20261220075654_private_crop_ingest.sql` to close direct writes after enabling the new upload endpoint. Older clients can still read existing reports, but must update to save new photos. Do not re-enable unvalidated writes as a fallback.

## Operational choices

- A listing price and stock count refer to a fixed sale pack. Use two 250 g packs to sell half a kilogram. Arbitrary variable-weight billing is outside this representation. Accept 1–99 packs per cart line and 2–99 for bulk minimums.
- Existing coupons stay reusable. Optional positive total_limit and buyer_limit on shop.coupons apply to new redemptions recorded since migration. Administrators can configure limits in the database. A placed order consumes the redemption even if later cancelled. Use a new code for a new campaign. Retrying the same order ID never counts twice.
- Existing chat and soil rows migrate inside the SQLite version upgrade. Weather preferences migrate on weather refresh. Local encrypted histories survive logout for the same account. Clearing app data or losing device keys can make local records unrecoverable. Keep signed builds on the same signing identity and test upgrades before distribution.
- A local logout clears device credentials even if server revocation cannot be confirmed. No refresh credential is retained for retry. Account deletion and global session revocation are separate operations.
- Product and proof photos are decoded and re-encoded server-side up to 1600 pixels on either side, 1.5 MB. Crop images are limited to 1024 pixels and 1 MB. Original metadata is discarded. Existing objects are unchanged.
- The advisory text filter is a conservative fallback, not a guarantee of agronomic correctness. Test with qualified local reviewers for all supported languages. External transcription and inference still process the data sent to those services.

## Repeatable checks

From the Git root run `node FarmEasy/security/check-secrets.mjs`. The check prints paths only. It covers selected file types and known patterns. Configure repository push protection separately.

From FarmEasy, with Node 26 and Deno 2, use an isolated test workspace.

```sh
npm install --prefix build/shop-test --ignore-scripts @electric-sql/pglite@0.3.14
npm install --prefix build/security --ignore-scripts jpeg-js@0.4.4
node --permission --allow-fs-read=* --allow-child-process --test supabase/tests/advisory_proxy_test.mjs supabase/tests/marketplace_payments.mjs supabase/tests/security.mjs supabase/functions/crop-report/test.mjs supabase/functions/_shared/*.test.mjs
node --test supabase/tests/marketplace.mjs
node --test --test-isolation=none supabase/tests/isolated_db.mjs
./gradlew --offline :app:testDebugUnitTest
```

The database suites use disposable in-memory PGlite with synthetic identities. The profile and storage tests emulate Supabase auth claims and storage tables, exercise migration policies, and extract the shop and proof bucket definitions. The marketplace lifecycle counts as one test with multiple assertions. Razorpay responses are local fixtures. A passing run does not establish hosted configuration, SMS delivery, or payment settlement.

Separate type, build and device checks may need cached dependencies or network access and a connected device.

```sh
deno check --no-lock supabase/functions/marketplace/index.ts supabase/functions/crop-report/index.ts supabase/functions/groq-advisory/index.ts
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
adb shell am instrument -w -e class com.example.farmeasy.SecurityControlsTest com.example.farmeasy.test/androidx.test.runner.AndroidJUnitRunner
```

The Node payment fixtures simulate the gateway. For acceptance, verify actual test capture, cancellation, retries, duplicate webhook delivery, refund reconciliation and concurrency in an isolated environment. Confirm the merchant dashboard, OTP policy, administrator MFA, backups and release signing separately. Do not map a payout account to a sample seller.
