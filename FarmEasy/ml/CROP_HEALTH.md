# FarmEasy crop health

## How to use it

Sign in and complete the farmer profile. Select English, Hindi or Marathi in the app settings. Choose a field view for patchy damage across one crop, a whole plant for growth changes or a close-up for an affected part. Take the photo in daylight. After selecting the photo you can choose a known crop or keep automatic identification. The app clears the crop selection for a new photo. Avoid printed images, collages, people and clutter. Check the preview before choosing **Check health & save**. A network connection is required for a new report. A report applies only to the pictured area. Confirm the crop and symptoms in the field before acting.

The app sends an oriented JPEG (longest edge up to 768 px, metadata stripped) through Supabase to NVIDIA, with Groq available as a fallback. Older clients use Groq only. It includes district/state and current weather if available. Open-Meteo receives profile coordinates for weather retrieval. Neither AI provider receives coordinates or account identifier from the app. An Indian calendar month informs seasonal suggestions. A single weather reading cannot establish infection or field conditions.

The report separates visible signs from possible causes, damage, first actions, nonchemical care, prevention, and seasonal checks. Numeric confidence appears only as the matching local leaf model's uncalibrated softmax score. There is no validated severity model. No product registry is connected. FarmEasy withholds specific chemical recommendations and rates and refers growers to a local Krishi Vigyan Kendra and the registered crop and target label. Generated guidance can be wrong. Never make treatment decisions from a single photograph.

## Decision path

* Android applies EXIF orientation, rejects unreadable, tiny, very dark, overexposed and low-contrast photos, then uses bilinear RGB 0–255 float inputs. The 160 px router handles scaling internally. The 128 px disease CNN expects raw input. See the preprocessing comparisons in the [app README](../README.md).
* The old success path used a produce class as both crop and condition. The replacement retains strong routing evidence for disagreement checks. A leaf candidate needs agreement on species, adequate total leaf score, condition score of at least 0.65 and a 0.15 margin. The local router has no standalone classes for fields, stalks or flowers. An unknown route can proceed only with a clear field or plant view or a flower, stem or sheath identified by the vision check. A harvested corn prediction cannot veto standing sugarcane, sorghum or millet on a matching scene.
* The vision model examines the JPEG without seeing the local model guess. It receives a crop hint only if the user selects one. An explicit crop conflict stops the report. For selected cereals and cane outside the leaf model’s training labels, Android drops the local condition and any maize leaf guess. No score is shown for such a result. The function checks crop, part, health status, condition, visual evidence and disagreements. It declines weak evidence and withholds specific disease names without corroboration. An unsupported photo may still resemble an allowed crop. A healthy result means no obvious visible injury.
* A separate text model call sees structured evidence and context without the image. It returns localized sections. Invalid or unsafe sections are suppressed, and invalid core results fail closed. The chemical safety section is fixed UI text. Pattern checks cannot guarantee the agronomic accuracy of generated text.
* The screen shows loading, uncertainty, connection and quota errors, and failed saves separately. A successful upload stores the JPEG in private Storage at `crop-reports/<uid>/<id>.jpg` and a JSON snapshot plus searchable columns in `public.disease_analyses`. Tap a recent report to open it. Confirm deletion to remove its image and row. The screen loads the latest 50 cloud entries plus previous local records. Older local data is never automatically uploaded. Storage and PostgreSQL are separate operations. A connection loss between writes or deletes can require manual reconciliation.

## Coverage

The leaf CNN has 38 classes across apple, blueberry, cherry, corn, grape, orange, peach, bell pepper, potato, raspberry, soybean, squash, strawberry and tomato. See the [ordered classes](../app/src/main/assets/crop_disease_labels.txt). Several crops have just healthy examples, or just one disease. There is no general healthy class across all plants.

The [vision allowlist](../supabase/functions/crop-report/index.ts) adds screening of produce and field crops including banana, mango, pomegranate, guava, papaya, rice, wheat, cotton, sugarcane, sorghum, millet, sunflower, groundnut and okra. Supported parts are leaf, leaf sheath, fruit, stem, root, tuber, flower, plant, pod and bulb. Visual decay or mold is a syndrome. Pathogen-level fruit identification, lab confirmation, accurate nutrient attribution, severity and yield loss are unsupported. Pest and possible nutrient stress are provisional visual categories with no measured real-world validation here. Any unlisted crop, including tea, coffee and rubber, is unsupported. Crop codes remain in English.

The shipped weights are unchanged. The earlier small MobileNetV2 candidate scored 79/114 compared with 111/114 for the existing disease head alone. This release extends inference with a multimodal model and adds external evaluation data. It does not train on those test samples. Field deployment still needs expert-labeled, independently held out whole plants, fruit, pests and nutrient cases across farms and seasons.

## Field checks on 14 December 2026

The update preserves visible patterns such as powdery coatings, rust-like spotting, localized fruit damage, sheath lesions and yellow midribs. Unexplained yellowing, striping or drying has a separate stress category. None of these signs alone proves a pathogen or nutrient deficiency. On uncertain images FarmEasy may show the observation and request another photo, without treatment advice.

The nine supplied examples were processed only by local models and excluded from the repository. None produced an accepted local disease label. Five routed to harvested corn. These are failure probes without independently verified diagnoses. Do not count them as a labeled test set.

Public live checks included [a sugarcane field](https://commons.wikimedia.org/wiki/File:Field_of_sugarcane_(Uttar_Pradesh).jpg), [maize tassels](https://commons.wikimedia.org/wiki/File:Tassels_of_maize.jpg), PlantDoc corn rust and [sugarcane test leaves](https://huggingface.co/datasets/YaswanthReddy23/Sugarcane_leaf). The field was recognized as sugarcane despite a local produce-corn route. The tassel was identified as a maize flower despite a local unknown route. A corn rust example returned rust-like spotting. A sugarcane rust sample was uncertain. A healthy cane sample with a pale central vein was initially flagged as stressed, prompting a normal-midrib check. On retest it was uncertain. A PlantVillage squash mildew fixture with the crop selected produced a matching powdery mildew prediction. Matching only the visible pattern now yields a descriptive syndrome without a disease score. These are development observations. The older accuracy table below is unchanged and does not measure the new version.

## Verification on 13 December 2026

| Task | N | Accepted | Correct | Accuracy | Macro precision | Macro recall | Macro F1 |
|---|---:|---:|---:|---:|---:|---:|---:|
| Local exact crop and condition, PlantVillage | 114 | 98 | 96 | 84.21% | 96.05% | 84.21% | 88.20% |
| Local exact crop and condition, PlantDoc | 30 | 6 | 1 | 3.33% | 10.00% | 3.33% | 5.00% |
| Live two-way health screening, development spot checks | 9 | 7 | 6 | 66.67% | 90.00% | 66.67% | 76.36% |

Abstentions count as wrong for accuracy and false negatives for recall. Macro averages weight each represented true label equally and use zero for undefined precision. The PlantVillage test split is relative to router training. The original CNN training membership is unknown. PlantDoc uses the first three sorted test photos in each of ten mapped categories. Plain apple and tomato leaf folders were mapped to healthy without independent verification. Images were resized and JPEG encoded. The small samples and folder labels limit interpretation.

The live row measures healthy versus visibly affected only. It includes the last completed responses during development, with retries and changes to the checks. It is neither a blind benchmark nor an exact disease score. The cloud results cannot establish a gain in disease accuracy. Both crop and binary health matched in six cases. No specific leaf pathogen was confirmed in the field subset.

| Public fixture | Returned result |
|---|---|
| First apple scab, corn rust and grape black rot test images | Correct crop and abnormal leaf symptoms |
| First plain apple leaf | Abnormal symptoms, counted as a false positive |
| First plain tomato leaf | No visible damage |
| First potato early and late blight leaves | Uncertain, including a tomato versus potato disagreement |
| Fresh banana b_f001 and rotten banana b_r001 | No visible damage and visible decay respectively |

An initial apple scab image was called rust before the specific-name restriction. A bitten apple returned uncertain. Groq also returned rate limits on some attempts. A packaged cedar rust fixture was uncertain and a live tomato early blight attempt was rate limited and then uncertain on retry. These extra probes are outside the nine field checks. On the Vivo, the local test fixtures cover seven named leaf predictions, uniform and unrelated images, an ambiguous leaf, and the produce guard. The live carrot test writes, reloads, views and deletes a temporary report. It requires a signed-in device and explicit instrumentation argument `-e liveCrop true`.

## Reproduce

Use Python with Pillow, NumPy and ai-edge-litert from the FarmEasy directory. [PlantVillage](https://github.com/spMohanty/PlantVillage-Dataset), [PlantDoc](https://github.com/pratikkayal/PlantDoc-Dataset) and [the fruit test set](https://huggingface.co/datasets/sbartleman/fresh-and-rotten-fruit) are downloaded to ignored build folders. Refer to the upstream terms before redistributing any images. The script writes source URLs and local results. External files may change.

```sh
python ml/check_field.py --download --download-pv
node supabase/functions/crop-report/test.mjs
```

The Node 24 tests mock network responses. For optional live testing, use a signed-in test user's short-lived FARMEASY_USER_JWT, SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY in the environment and pass `--cloud N` to evaluate up to N public fixtures. This uses quota, transmits the images, and caches local JSON. Cached results may span versions. Use a clean evaluation directory for separate trials. No access credentials belong in the repository.

For a fresh backend, apply the existing profile and advisory quota migrations before `20261213155755_private_crop_reports.sql` and `20261213162049_crop_rate_limits.sql`. Deploy `crop-report` with JWT verification enabled and the existing server-side GROQ_API_KEY. The function defaults to qwen/qwen3.8-27b for images and openai/gpt-oss-120b for text. GROQ_VISION_MODEL and GROQ_MODEL override them. The chatbot and reports share the current 20 requests per account per hour quota, and provider limits also apply. No service role key is used by Android.

## Repeated requests and cooldowns

Each completed check, including an uncertain assessment, uses one request. The Edge Function reserves the request before calling either AI provider. On provider or advisory failures it attempts a refund using a single-use ticket that stays on the server. A network interruption or process crash can prevent release. The app distinguishes the account window (reset at the next UTC hour) from provider throttling and shows a countdown using the [Groq retry interval](https://console.groq.com/docs/rate-limits) or a one-minute default. No image is automatically resubmitted.

Within a signed-in app session the most recent saved photo is reused for ten minutes if the normalized JPEG, crop selection and language match and the report remains available. Repeated scans during this interval use the original weather context. Opening an existing history entry does not call either AI provider.

## Provider smoke test, 15 December 2026

The hosted Nemotron 3 Super endpoint returned HTTP 410. We switched to Nemotron 3 Ultra for text and kept Nano Omni for vision. The following are single requests from one Android phone, including network time. All prompts used the same tomato irrigation question in English and requested one of three answer languages. The timing comparison preceded the final language prompt adjustment.

| Requested language | Ultra | Groq GPT-OSS 120B |
| --- | ---: | ---: |
| English | 2.84 s | 1.27 s |
| Hindi | 10.86 s | 1.10 s |
| Marathi | 3.27 s | 1.45 s |

The three calls reported 410 total tokens for Ultra and 775 for Groq. The APIs did not report billed currency amounts. Groq included some Hindi in its English answer. Marathi phrasing from Ultra needs further review. This was a connectivity and formatting check, not a ranking of agronomic quality.

For the blind comparison, the app re-encoded public test images as JPEG at quality 88, with no region or local prediction. Both providers returned healthy for the carrot. On TomatoEarlyBlight3, Nano Omni reported lettuce with chewing damage. Groq Qwen reported tomato with leaf spot. Neither identified the reference condition correctly. The updated guard requires independent crop evidence on Omni leaf close-ups. A subsequent run using the app's normal JPEG encoding and local TFLite evidence returned uncertain with no treatment. The offline classifier test separately recognized this fixture as tomato early blight.

Do not use these two examples to claim an accuracy improvement. Retain the disagreement checks and evaluate more labeled field images before expanding coverage.
