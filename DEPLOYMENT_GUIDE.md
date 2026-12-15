# Deployment guide

1. Follow SETUP_REQUIRED.md to create a staging Supabase project and configure SMS.
2. Review baseline and additive migrations, then apply them to staging using an authorized Supabase CLI session. Use the rollback-only SQL verification script with psql and ON_ERROR_STOP enabled.
3. Set NVIDIA_API_KEY and GROQ_API_KEY in Supabase function secrets. Deploy both groq-advisory and crop-report from FarmEasy/supabase/functions with their relative _shared/ai.ts and _shared/budget.ts dependencies plus _shared/speech.ts for groq-advisory and JWT verification enabled. Confirm access with an authenticated staging user.
4. Copy FarmEasy/local.properties.example entries into the ignored local.properties using the staging project's public values. From FarmEasy run .\gradlew.bat :app:assembleDebug. The APK is under app/build/outputs/apk/debug.
5. Verify OTP, onboarding, restart, profile editing, cross-account isolation, farm/crop CRUD and live advisory on an authorized device before distributing a build.

Production deployment requires passing the remaining release gates in IMPLEMENTATION_STATUS.md.

## AI rollout and verification

Keep both API keys on the server. The existing route names preserve installed clients. Requests without the updated provider notice header stay on Groq. Updated Android requests use X-FarmEasy-AI dual-v1. Set FARMEASY_AI_PRIMARY to groq for a server-side rollback. For a comparison only, nvidia-only disables fallback. Every mode still requires the same sign-in and quota checks.

Default text model is nvidia/nemotron-3-ultra-550b-a55b. Vision uses nvidia/nemotron-3-nano-omni-30b-a3b-reasoning. The shared adapter accepts server-side overrides NVIDIA_TEXT_MODEL, NVIDIA_VISION_MODEL, GROQ_MODEL and GROQ_VISION_MODEL. Readout uses the highest-quality matching offline voice. Phone mode uses Android on-device recognition on supported devices (API 31+). Input packs are independent of readout voices. On Android 13+ FarmEasy checks installed input packs, preferring an exact match then a variant of the same language. If the phone reports a downloadable pack, the user can request it. The phone controls download completion. When a language is missing, Speak now enables Whisper for the session and starts a fresh recording with microphone permission. Cancel keeps audio offline. Local commands bypass the language model. Android 14+ can switch input languages where supported. Older versions rely on the selected input language. Reply language detection checks recognized words and language hints. Open-Meteo supplies weather and only the crop advice stage sees available weather and district context.

The provider may change on a timeout, throttling, invalid credentials, missing model, upstream server failure or unusable response format. A valid uncertain diagnosis, explicit refusal or user quota block ends the request. This preserves one user allowance per request even when the provider changes. Responses include per-stage provider, model, elapsed milliseconds and total tokens when reported. Never infer billing from token counts alone.

From the repository root with Node 24 or later:

```
node --test FarmEasy/supabase/functions/_shared/ai.test.mjs FarmEasy/supabase/functions/_shared/speech.test.mjs FarmEasy/supabase/functions/crop-report/test.mjs FarmEasy/supabase/tests/advisory_proxy_test.mjs
```

On a signed-in test device with debug and androidTest APKs installed, run the comparison only with permission to consume quota and send bundled public samples. No history is saved. Review the answers and crop outcomes manually. By default the test compares both providers without crop hints and checks routing and script. Add -e mode dual-v1 to exercise the app path with on-device evidence and verify that ambiguous samples abstain or agree with the expected class. Use -e case Marathi or -e case TomatoEarlyBlight3 to limit quota usage. These are smoke tests, not an accuracy study.

```
adb shell am instrument -w -e liveProviders true -e class com.example.farmeasy.ProviderComparisonTest com.example.farmeasy.test/androidx.test.runner.AndroidJUnitRunner
```

## Voice and request budgets

Apply 20261215065013_feature_ai_budget.sql before deploying these functions. Existing legacy RPCs are retained so the previous deployment can be restored. Edge Functions choose random one-time tickets, validate users with PostgREST and refund failed calls. The private table intentionally has no client policies or direct client grants. It stores identifiers, feature and time only. Old tickets are pruned on the next reservation by the same account.

Hourly caps per signed-in account are 60 chat, 30 crop, 40 voice and 10 recommendation requests. They reset at the top of the UTC hour. The combined daily budget is 120 at midnight India time. Whisper uses a separate 40/hour and 60/day per account. Client feature labels are for allocation, not authorization. The shared daily ceiling still applies if a client changes labels. Third-party quotas are shared across users and can be lower. Provider retries are bounded. On upstream throttling a warm worker avoids the throttled model until Retry-After expires, using the backup when permitted. This does not pool capacity across workers or guarantee free production service.

Use Voice options to opt in to Whisper for this screen session. It sends up to 15 seconds of mono PCM via Supabase to Groq Whisper Large V3, including commands. FarmEasy does not persist recordings. Transcripts used for advice enter local chat history. Cloud services receive the question and up to one recent exchange for three minutes. Hands-free mode starts only after the mic is tapped and ends after five turns, an error, navigation, or leaving the foreground. Pause or stop via controls during playback. To interrupt with a command, tap the microphone before speaking. No always-on wake word is used. Resume can restart the sentence or answer when the OS voice does not supply progress offsets.

In-memory answer cache keys include the account, language, feature and complete prompt. Standard replies expire after ten minutes, time-sensitive keywords after a minute and seasonal recommendations after thirty minutes. Clearing chat clears this cache. Existing saved reports can be reopened without an AI request.

Opt-in live test with synthetic English, Hindi and Marathi speech on a signed-in test phone with installed language packs:

```
adb shell am instrument -w -e liveSpeech true -e class com.example.farmeasy.VoiceIntegrationTest com.example.farmeasy.test/androidx.test.runner.AndroidJUnitRunner
```
