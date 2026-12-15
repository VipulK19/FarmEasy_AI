# Deployment guide

1. Follow SETUP_REQUIRED.md to create a staging Supabase project and configure SMS.
2. Review baseline and additive migrations, then apply them to staging using an authorized Supabase CLI session. Use the rollback-only SQL verification script with psql and ON_ERROR_STOP enabled.
3. Set NVIDIA_API_KEY and GROQ_API_KEY in Supabase function secrets. Deploy both groq-advisory and crop-report from FarmEasy/supabase/functions with their relative _shared/ai.ts dependency and JWT verification enabled. Confirm access with an authenticated staging user.
4. Copy FarmEasy/local.properties.example entries into the ignored local.properties using the staging project's public values. From FarmEasy run .\gradlew.bat :app:assembleDebug. The APK is under app/build/outputs/apk/debug.
5. Verify OTP, onboarding, restart, profile editing, cross-account isolation, farm/crop CRUD and live advisory on an authorized device before distributing a build.

Production deployment requires passing the remaining release gates in IMPLEMENTATION_STATUS.md.

## AI rollout and verification

Keep both API keys on the server. The existing route names preserve installed clients. Requests without the updated provider notice header stay on Groq. Updated Android requests use X-FarmEasy-AI dual-v1. Set FARMEASY_AI_PRIMARY to groq for a server-side rollback. For a comparison only, nvidia-only disables fallback. Every mode still requires the same sign-in and quota checks.

Default text model is nvidia/nemotron-3-ultra-550b-a55b. Vision uses nvidia/nemotron-3-nano-omni-30b-a3b-reasoning. The shared adapter accepts server-side overrides NVIDIA_TEXT_MODEL, NVIDIA_VISION_MODEL, GROQ_MODEL and GROQ_VISION_MODEL. Speech recognition and readout stay on Android. FarmEasy sends the question text, never a microphone recording, to the advisory endpoint. Voice navigation shortcuts are local. Open-Meteo supplies weather and only the crop advice stage sees available weather and district context.

The provider may change on a timeout, throttling, invalid credentials, missing model, upstream server failure or unusable response format. A valid uncertain diagnosis, explicit refusal or user quota block ends the request. This preserves one user allowance per request even when the provider changes. Responses include per-stage provider, model, elapsed milliseconds and total tokens when reported. Never infer billing from token counts alone.

From the repository root with Node 24 or later:

```
node --test FarmEasy/supabase/functions/_shared/ai.test.mjs FarmEasy/supabase/functions/crop-report/test.mjs FarmEasy/supabase/tests/advisory_proxy_test.mjs
```

On a signed-in test device with debug and androidTest APKs installed, run the comparison only with permission to consume quota and send bundled public samples. No history is saved. Review the answers and crop outcomes manually. By default the test compares both providers without crop hints and checks routing and script. Add -e mode dual-v1 to exercise the app path with on-device evidence and verify that ambiguous samples abstain or agree with the expected class. Use -e case Marathi or -e case TomatoEarlyBlight3 to limit quota usage. These are smoke tests, not an accuracy study.

```
adb shell am instrument -w -e liveProviders true -e class com.example.farmeasy.ProviderComparisonTest com.example.farmeasy.test/androidx.test.runner.AndroidJUnitRunner
```
