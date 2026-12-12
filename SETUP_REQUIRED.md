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

## Email and Google signup

Apply the verified-email profile migration before testing. In Supabase, enable Email and keep email confirmation enabled. Allow the exact redirect URL `https://vipulk19.github.io/FarmEasy_AI/confirmed.html`. Keep `com.example.farmeasy://auth/email-confirmed` for older links. Publish only the contents of `confirmation/` at the root of the gh-pages branch. Forks must change the HTTPS destination in SupabaseAuthService and the allowlist to a domain they control.

The signup page displays instructions and discards the callback parameters. The Android button only opens the sign-in form. Password sign-in checks verification with Supabase. For a pending signup, choose Email, enter the address and tap Resend first-time verification. The app calls `/auth/v1/resend` with type `signup` and a fresh PKCE challenge. No password is required. A successful response does not prove inbox delivery. Test success with `?code=sample`, failure with `#error=access_denied`, and a neutral message without parameters. Supabase's built-in email sender is intended for testing with project team addresses. Configure custom SMTP for public signup. For Brevo use a verified sender, `smtp-relay.brevo.com`, port `587`, the SMTP login and a dedicated SMTP key in Supabase Auth settings. Keep these credentials out of the app. Disable link tracking for confirmation messages and test with a controlled address outside the project team before release.

For passwordless login, also allow `https://vipulk19.github.io/FarmEasy_AI/signin.html`. Choose Email, enter an existing account address and tap Email me a sign-in link. Open the latest link on the requesting phone and select Continue to FarmEasy. The app uses PKCE with an encrypted device-local verifier and disables new account creation for this action. A failed or expired link can be replaced from the Email screen. Password sign-in and repeat signup do not request login links.

For Google, create a Web application OAuth client in Google Auth Platform. Set its authorized redirect URI to the Supabase Google callback displayed in the provider panel. Enter the client ID and secret there and enable the provider. Add the exact redirect URL `com.example.farmeasy://auth/google` under Supabase Authentication URL Configuration. Keep the OAuth secret in Supabase. If the Google OAuth audience is in testing, allowlist the Google account you will use.

Test new email signup, a sign-in attempt before confirmation, confirmation followed by password sign-in, and authenticated profile creation. In the Google flow, use the device's browser and complete sign-in on the device that initiated it. Confirm onboarding, relaunch the app, and check that both returning accounts restore correctly. Check that SMS sign-in still works independently.
