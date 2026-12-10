# Setup required

| Service | Requirement and configuration | Verification |
|---|---|---|
| Supabase | Mandatory. Create a non-production project. In Project Settings use the project HTTPS URL and publishable key in Android's ignored local.properties. Use authorized Supabase CLI access to apply reviewed migrations to the test project. | Verify two independent users cannot read or write each other's records. |
| SMS | Mandatory. Enable Phone Auth and register a supported provider. Configure the provider credentials and sender/verification service in the Supabase dashboard. Confirm Indian sender/template registration and delivery options with the provider. SMS billing and trial delivery restrictions are provider-specific. | Verify a code delivered to a controlled phone, wrong/expired codes, resend limits and session restoration. |
| Groq | Required for generated advice. Create a server API key in Groq Console and set it as an Edge Function secret. | Verify authenticated requests and provider errors after deploying the proxy to a test project. |
| Razorpay | Required to verify online checkout. Obtain test credentials and a test webhook signing secret from the dashboard. Configure both server-side. | Run gateway sandbox and signed webhook tests before any live payments. |
| Push | Optional for local reminders, required for remote events. Register the Android app in Firebase and configure public app metadata and private server delivery credentials in their respective environments. | Verify permission, token rotation and deep links on a device. |
| Geocoding, shipping, market data | Select providers or authorized datasets when integrating those modules. Store private provider credentials server-side. | Verify real coverage and data attribution in staging. |

Supabase, Groq and Firebase have plan-dependent quotas. Check provider dashboards before enabling billing. Keep privileged credentials in backend secret stores.
