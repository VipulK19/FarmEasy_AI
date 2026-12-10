# Test report

## Executed

| Check | Result |
|---|---|
| Android assembleDebug | Passed. Debug APK generated. |
| Android testDebugUnitTest | Passed. 21 tests, zero failures or errors. |
| Android lintDebug | Passed on retry with zero errors and 62 warnings. The first online attempt hit a detector crash. |
| Android assembleDebugAndroidTest | Passed. Instrumentation APK compiled. |
| Advisory proxy tests | Seven passed with mocked PostgREST and Groq using node --test FarmEasy/supabase/tests/advisory_proxy_test.mjs. |
| PostgreSQL migrations and ownership checks | Passed on an isolated local PostgreSQL 19 instance with a minimal Supabase Auth fixture schema. Applied all three migrations and checked profile and farm isolation, cross-account crop updates, verified-phone protection, disabled direct order writes and independent advisory quotas. Fixture changes rolled back and server stopped. |

## Verification still required

- ADB reported zero attached devices. Execute connectedDebugAndroidTest on an authorized staging device.
- Live Supabase Auth and REST, SMS delivery, and Groq provider responses require staging configuration and a controlled test number. Local PostgreSQL tests exercise policies and SQL, while the advisory tests mock the hosted request boundaries.
- Live settlement, refunds, background synchronization, and the remaining catalogue workflows await implementation and their own end-to-end tests.
