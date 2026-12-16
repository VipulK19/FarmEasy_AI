# FarmEasy — AI-Based Smart Farmer Advisory Platform

**Academic Context:** Final-Year B.Tech Computer Science & Business Systems Mega Project  
**Platform:** Android (API 24 - 37)  
**Primary Language:** Kotlin (v2.2.10)  
**UI Framework:** Jetpack Compose + Material 3 (Design System)  
**Architecture:** Clean Architecture + MVVM + Offline-First Local Persistence  
**Backend:** Supabase PostgreSQL + Edge Functions (Optional Cloud Sync)  
**AI Advisory:** Groq with NVIDIA Nemotron 3 fallback via authenticated Supabase Edge Functions
**Weather:** Open-Meteo REST API  

---

## 1. Project Overview

**FarmEasy** is a unified mobile agricultural decision-support platform designed to empower farmers with actionable agronomic intelligence. The platform bridges the gap between field challenges and scientific expertise by offering:

- **AI Agricultural Advisory:** Multilingual dialogue (English, Hindi, Marathi) using Groq GPT-OSS 120B with Nemotron 3 Ultra as backup with agronomic safety constraints.
- **Crop Disease Detection:** On-device leaf classification across 38 crop and condition classes, with model scores and optional agronomic guidance.
- **Soil Health & NPK Assessment:** Algorithmic fertility scoring based on ICAR standards, generating tailored fertilizer split applications (Urea, DAP, MOP, Lime/Gypsum).
- **Custom Canvas Visualizations:** Native Jetpack Compose Canvas implementations for 7-day temperature/rain trend curves and circular NPK fertility gauges.
- **Government Schemes & Subsidies:** Database of verified government initiatives (PM-KISAN, PMFBY, SMAM, PMKSY) with eligibility rules, required document checklists, and official portal links.
- **Agricultural Loans & Credit:** Kisan Credit Card (KCC) interest subvention schemes and machinery financing.
- **Agri Dealer Locator:** Certified fertilizer, seed, and equipment dealer directory with Haversine distance calculations and OpenStreetMap geo-navigation.
- **Kisan Marketplace** uses a Supabase catalog, seller inventory and order tracking. See [test store setup](../MARKETPLACE_SETUP.md) for Razorpay, deployment and release gates.
- **Weather & Spray Window Advisory:** Live Open-Meteo integration providing 7-day forecasts and agrochemical spray window evaluations (wind speed and precipitation checks).
- **Hands-Free Voice Assistant:** Interactive speech-to-text (STT) and text-to-speech (TTS) voice interaction in regional languages.

> **Decision-Support Notice:** FarmEasy serves as an agricultural decision-support tool. It does not replace certified agronomist evaluations or laboratory soil health tests. Chemical treatment recommendations emphasize protective gear and approved CIB&RC dosages.

---

## 2. Architecture & Design Principles

The application strictly follows **Clean Architecture** principles across Presentation, Domain, and Data layers:

```
┌────────────────────────────────────────────────────────┐
│                   Presentation Layer                   │
│  Jetpack Compose Material 3 Screens + MVVM ViewModels  │
│      Immutable StateFlow UI States + Sealed Events     │
└───────────────────────────▲────────────────────────────┘
                            │
┌───────────────────────────┴────────────────────────────┐
│                      Domain Layer                      │
│     Pure Kotlin Immutable Models (No Android/DB DTOs)  │
│   Repository Interfaces + Business Logic Use Cases     │
└───────────────────────────▲────────────────────────────┘
                            │
┌───────────────────────────┴────────────────────────────┐
│                       Data Layer                       │
│    Local SQLite Helper (DAOs) + PreferencesDataStore   │
│   Ktor HTTP REST Client (Open-Meteo, Supabase)         │
│    Repository Implementations + Sample Data Seeder     │
└────────────────────────────────────────────────────────┘
```

### Key Architectural Highlights:
1. **Decoupled Dependency Injection:** Built with an application-level `AppContainer` (`DefaultAppContainer`) providing singletons for all repositories, DAOs, services, and domain use cases.
2. **Offline-First Persistence:** Robust local SQLite persistence (`FarmEasyDatabaseHelper`) with DAOs (`FarmDao`, `CropDao`, `DiseaseDao`, `SoilDao`, `CartDao`, `ChatDao`, `NotificationDao`). The application functions offline and transparently caches data.
3. **Local Demo:** An explicit entry point is available in an unconfigured debug build. Staging builds use verified mobile sign-in.

---

## 3. Project Directory Structure

```
FarmEasy/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/example/farmeasy/
│   │   │   │   ├── FarmEasyApplication.kt
│   │   │   │   ├── MainActivity.kt
│   │   │   │   ├── di/
│   │   │   │   │   └── AppContainer.kt
│   │   │   │   ├── navigation/
│   │   │   │   │   ├── Screen.kt
│   │   │   │   │   └── NavGraph.kt
│   │   │   │   ├── ui/
│   │   │   │   │   ├── theme/
│   │   │   │   │   │   ├── Color.kt
│   │   │   │   │   │   ├── Spacing.kt
│   │   │   │   │   │   ├── Theme.kt
│   │   │   │   │   │   └── Type.kt
│   │   │   │   │   └── components/
│   │   │   │   │       ├── BarsAndNav.kt
│   │   │   │   │       ├── ButtonsAndCards.kt
│   │   │   │   │       ├── CanvasCharts.kt
│   │   │   │   │       └── FeedbackAndInputs.kt
│   │   │   │   ├── domain/
│   │   │   │   │   ├── model/
│   │   │   │   │   │   └── DomainModels.kt
│   │   │   │   │   ├── repository/
│   │   │   │   │   │   └── RepositoryInterfaces.kt
│   │   │   │   │   └── usecase/
│   │   │   │   │       └── UseCases.kt
│   │   │   │   ├── core/
│   │   │   │   │   ├── common/
│   │   │   │   │   │   ├── AudioSpeechManager.kt
│   │   │   │   │   │   └── NetworkMonitor.kt
│   │   │   │   │   └── ml/
│   │   │   │   │       ├── CropDiseaseClassifier.kt
│   │   │   │   │       └── SoilRecommendationEngine.kt
│   │   │   │   ├── data/
│   │   │   │   │   ├── local/
│   │   │   │   │   │   ├── FarmEasyDatabaseHelper.kt
│   │   │   │   │   │   ├── PreferencesDataStore.kt
│   │   │   │   │   │   └── dao/LocalDaos.kt
│   │   │   │   │   ├── remote/
│   │   │   │   │   │   ├── KtorClientProvider.kt
│   │   │   │   │   │   ├── groq/GroqService.kt
│   │   │   │   │   │   ├── supabase/SupabaseServices.kt
│   │   │   │   │   │   └── weather/OpenMeteoService.kt
│   │   │   │   │   ├── repository/
│   │   │   │   │   │   └── RepositoryImplementations.kt
│   │   │   │   │   └── sample/
│   │   │   │   │       └── SampleData.kt
│   │   │   │   └── feature/
│   │   │   │       ├── auth/
│   │   │   │       ├── dashboard/
│   │   │   │       ├── chatbot/
│   │   │   │       ├── disease/
│   │   │   │       ├── soil/
│   │   │   │       ├── recommendations/
│   │   │   │       ├── schemes/
│   │   │   │       ├── farm/
│   │   │   │       ├── dealer/
│   │   │   │       ├── marketplace/
│   │   │   │       ├── weather/
│   │   │   │       ├── voice/
│   │   │   │       ├── notifications/
│   │   │   │       └── profile/
│   │   │   ├── res/
│   │   │   │   └── values/
│   │   │   │       ├── strings.xml
│   │   │   │       ├── colors.xml
│   │   │   │       └── themes.xml
│   │   │   └── AndroidManifest.xml
│   │   └── test/
│   │       └── java/com/example/farmeasy/
│   │           └── FarmEasyDomainTests.kt
│   └── build.gradle.kts
├── supabase/
│   └── migrations/
│       └── 20260101_init_farmeasy_schema.sql
├── gradle/
│   └── libs.versions.toml
├── build.gradle.kts
└── settings.gradle.kts
```

---

## 4. Supabase & Cloud Backend Configuration

Use a Supabase staging project with the migrations and phone authentication enabled. Set the public URL and publishable key in the ignored `local.properties` using `local.properties.example`. Store NVIDIA_API_KEY and GROQ_API_KEY as Supabase function secrets. See [setup requirements](../SETUP_REQUIRED.md), [deployment](../DEPLOYMENT_GUIDE.md), and [implementation status](../IMPLEMENTATION_STATUS.md).

---

## 5. Build and Test Instructions

### Prerequisites
- JDK 17, 21, or 26
- Android SDK 37 (Build Tools 36.0.0+)
- Android Studio Ladybug / Meerkat or later

### Running Tests
Execute the unit test suite:
```bash
./gradlew testDebugUnitTest
```
All unit tests in `FarmEasyDomainTests.kt` validate domain rules, soil calculations, form validation, and cart pricing.

### Building Debug APK
Assemble the APK binary:
```bash
./gradlew assembleDebug
```
The output APK is generated at:
```
app/build/outputs/apk/debug/app-debug.apk
```

---

### Village weather

Home uses the profile village, district and state. If a unique match is unavailable, open Weather and search for a village or nearby town. Tap the matching place. **Change village or city** lets you change the forecast without changing your profile. **Use profile village** restores the automatic choice.

Place names are sent to [Open-Meteo geocoding](https://open-meteo.com/en/docs/geocoding-api), with Android Geocoder as a fallback. The optional **Use my current location** button requests approximate location once and rounds the position to two decimal places for the forecast. No background tracking is used. The selected forecast location is remembered in account-specific preferences on the phone. The farm form stores the selected settlement's location, not a surveyed parcel boundary. Crop reports use the profile region for weather so travel does not change the agricultural context.

Run WeatherPlaceTest for matching rules. WeatherLocationTest with instrumentation argument `-e liveWeather true` uses public locations and separate preferences to check a seven-day forecast, place changes and reset.

### Crop disease model

See [Crop health checks and results](ml/CROP_HEALTH.md) for deployment, private history, limitations, and field validation.

The bundled TensorFlow Lite model is a float32 export of Ishan Madhusha's [MIT-licensed trained CNN](https://github.com/PAIshanMadusha/crop-disease-detection-cnn-model/tree/260154380e2c21a064d3c2caf122c2976b242178). The model expects raw RGB values (0–255) in a 128 × 128 image. Output indices follow the source model's 38-class order in `app/src/main/assets/crop_disease_labels.txt`.

Before diagnosis, a separate MobileNetV2 classifier distinguishes 14 leaf crop types, 34 produce classes, and an unknown class. It uses ImageNet transfer learning, image augmentation, class weighting, and unrelated training examples. The produce dataset's capsicum and bell pepper folders share one label, as do corn and sweetcorn. For leaves, the two models must agree on the crop. The app checks produce and leaves through the authenticated crop-report function. A produce identity alone cannot produce a report.

Uniform photos are rejected. A local produce route or leaf condition needs a score of at least 65% and a 15-point lead. For a top-ranked leaf route, the router sums the leaf scores, applies the same minimum and margin against the strongest non-leaf alternative, and requires its top crop to agree with the disease CNN. Unknown training samples and these thresholds reduce forced guesses. Other photographed objects can still land inside a supported class, and the model scores are not calibrated probabilities of correctness.

Training code lives in `ml/train_image_router.py`. The training data directory contains `produce.zip` using the [Kaggle train/validation/test folder structure](https://www.kaggle.com/datasets/kritikseth/fruit-and-vegetable-image-recognition), `leaves/{train,test}/<crop>/<image>` sampled from the [PlantVillage color manifests](https://huggingface.co/datasets/mohanty/PlantVillage), `unknown.parquet` from the [CIFAR-10 test parquet](https://huggingface.co/datasets/uoft-cs/cifar10), and `imagenette2-160.tgz` from [Imagenette](https://github.com/fastai/imagenette). Pass the ImageNet MobileNetV2 weights for alpha 0.75 and resolution 160 (no classification head) as the second argument. The script exports the model and matching label order together and evaluates the exported model. The packaged export used up to 50 training and six validation images per original produce folder, all available produce test images, and seven training and three test images per PlantVillage condition. The script removes exact decoded duplicates across splits.

For field validation, group photos by plant and capture session before splitting. Add field examples of similar leaf species, different produce varieties, mixed scenes, and unsupported plants. Compare per-class recall and false acceptance on these photos before adjusting the score and margin thresholds.

In the original router benchmark, the exported router identified 104 of 120 produce images and rejected seven. It rejected all 800 unrelated images in the CIFAR-10 and Imagenette test sample. A desktop comparison using the same RGB bilinear sampler and the same exported models on 114 labeled leaf photos found 89 correct, 23 abstentions and two incorrect with the previous routing rule. The current rule produced 96 correct, 16 abstentions and two incorrect. On the router's 266 training leaf photos it produced 260 correct, four abstentions and two incorrect. The original disease CNN's training membership is unknown. On the 114 test leaves, bypassing the router for a preprocessing audit gave 111 correct top-1 disease labels with raw RGB, three with RGB divided by 255, and 29 with raw BGR. These are disease-head scores before confidence filtering. These counts describe the sampled datasets and do not establish field accuracy.

#### Run a prediction or train a candidate

From the `FarmEasy` directory, install NumPy, Pillow and either `ai-edge-litert` or TensorFlow in the Python environment. Run the same pair of packaged models from the command line:

```sh
python ml/predict_disease.py app/src/androidTest/assets/sample_leaves/AppleScab2.JPG
```

The local Python utility distinguishes disease, pest, healthy leaves and uncertain photos. Produce is uncertain with a crop hint. Optional GROQ_API_KEY enables a text-only advisory for accepted local predictions. Android requires the authenticated image assessment for a new report and displays uncertainty or service errors when the check fails.

For disease training, install TensorFlow and arrange separate plant-level splits under `data/{train,validation,test}/<label>/`, using the exact 38 folder names in `crop_disease_labels.txt`. Use a new output directory:

```sh
python ml/train_disease.py data candidate-assets
```

The trainer uses MobileNetV2 ImageNet weights, training-only augmentation, Adam with sparse categorical cross-entropy, validation-based early stopping and a lower learning rate for fine-tuning. Pass `--weights <file>` for local backbone weights. Both inference paths supply raw RGB. The candidate graph contains the MobileNetV2 rescaling layer. Training exports the disease TFLite file and its ordered labels and reports candidate and packaged disease-only top-1 scores on the same test images. In a small-data run with 228 training photos and 38 validation photos, the exported MobileNetV2 candidate recognized 79 of the 114 test leaves, compared with 111 for the packaged CNN. FarmEasy continues to ship the CNN. To deploy a validated candidate, copy both files into `app/src/main/assets` alongside the router and rerun the end-to-end fixture tests.

Run `./gradlew connectedDebugAndroidTest` with an Android device or emulator to exercise the packaged model using the sample leaf photos.

The Android test fixtures include apple and carrot photos from the produce dataset's test split and a [public-domain SpaceX launch photo](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.rocket).

## 6. Verification and Acceptance Checklist

| Item | Requirement | Status |
|---|---|---|
| 1 | Gradle sync & clean compilation | Verified (BUILD SUCCESSFUL) |
| 2 | All 14 feature screens & Navigation Compose | Implemented & Linked |
| 3 | Material 3 Agricultural Theme (Light & Dark) | Implemented (`Theme.kt`, `Color.kt`) |
| 4 | Clean Architecture (UI, Domain, Data) | Strict separation maintained |
| 5 | Offline-First SQLite Local Persistence | Implemented with SQLite OpenHelper & DAOs |
| 6 | Ktor REST Client & Open-Meteo Integration | Implemented & verified |
| 7 | Custom Canvas Visualizations (NPK & Weather) | Implemented (`CanvasCharts.kt`) |
| 8 | STT Speech Recognition & TTS Readout | Implemented (`AudioSpeechManager.kt`) |
| 9 | Explicit Demo Mode Indicators | Transparently surfaced on unconfigured services |
| 10 | Automated Unit Tests | 100% Passing (`testDebugUnitTest`) |
| 11 | Supabase SQL Schema & RLS Policies | Included in `supabase/migrations/` |
