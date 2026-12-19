# Agri Dealer Locator

FarmEasy reads a PostGIS directory over authenticated Supabase REST. No new Android key is required. The app never requests background location, telephone or contacts permission. It opens the dialler for a call and a Google Maps URL for navigation. Opening the optional additional search passes an approximate search centre and category to Google Maps.

## Sources and coverage

The initial directory uses a reviewed selection from [Geofabrik Western Zone](https://download.geofabrik.de/asia/india/western-zone/), © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL 1.0. The OSM-derived data and list of OSM IDs are available under [ODbL](https://opendatacommons.org/licenses/odbl/1-0/). Retain attribution and share-alike terms for the derived database. Community records have not been independently verified. Way coordinates approximate the centre of the geometry, not an entrance.

Results reflect the latest imported records, not a live Places feed. Community tags are sparse in parts of Maharashtra. No phone, business photo, rating, review link or schedule is invented. Only simple, unambiguous same-day schedules are evaluated in India time. Special holidays and temporary closures may change actual availability. Show the original hours for other schedules.

## Setup and refresh

1. Apply [the migration](supabase/migrations/20261219132525_dealer_locator.sql) once in a Supabase project with PostGIS in the extensions schema. It was applied directly on the FarmEasy project. Reconcile migration history before a subsequent CLI push. Use the existing Supabase URL and publishable key.
2. Run the following from the FarmEasy directory with Node.js and PowerShell. Download the extract once per refresh, not once per search. Review Geofabrik usage and attribution requirements before scheduling updates.

```powershell
New-Item -ItemType Directory -Force build/dealers
npm.cmd install --prefix build/dealers --ignore-scripts --no-audit osm-pbf-parser@2.3.0
curl.exe -fL https://download.geofabrik.de/asia/india/western-zone/western-zone-latest.osm.pbf -o build/dealers/west.osm.pbf
$env:NODE_PATH=(Resolve-Path build/dealers/node_modules).Path
node supabase/dealer-import.cjs build/dealers/west.osm.pbf build/dealers/west.json
```

3. Inspect the JSON and the separate .candidates file. Review new IDs on OpenStreetMap for agricultural relevance, business name, coordinate and public business contact. Update supabase/dealer-reviewed-ids.txt and rerun. Do not upload unreviewed candidates. Inspect changes to existing listings too. The generated west.json.sql uses base64 to transport UTF-8 JSON safely. Apply the reviewed upsert through the Supabase SQL editor. Mark closed or invalid listings inactive separately. The importer never deletes rows, reactivates hidden listings or verifies businesses. To expand coverage, repeat with another India extract and reviewed IDs.
4. For a registered FarmEasy dealer an administrator must check the business details and permission to publish them. Insert via a trusted backend or SQL editor into public.dealer_directory with id prefixed farm: and a stable lowercase ID, name, categories, lat and lon. Populate verified_at only after review. Unverified farm records are hidden. Optional fields include address, phone, hours, HTTPS image, rating, review_count and reviews_url. Use only licensed, reliable sources. Categories are seed, fertilizer, pesticide, equipment, tractor, irrigation, nursery and service. A marketplace farm is not automatically an agricultural input dealership.

## Query behaviour and testing

- The app sends the centre rounded to 0.001 degrees via POST and never saves a farmer location in the directory. PostGIS returns up to 1,000 candidates with 100 metres padding for rounding. Android filters using WGS84 straight-line distance from the original centre. Duplicate names or matching phone numbers within 75 metres are merged, preferring verified entries. The default radius is 50 km. A favourite is a private user-to-dealer relationship, filtered by the current search area.
- Map mode requests only visible tiles via an identified, HTTP-caching client. The map provider can infer the visible area. Follow the [OSM tile policy](https://operations.osmfoundation.org/policies/tiles/). Switch to a dedicated tile host before high-volume rollout. Do not prefetch or bulk-download tiles. Offline refresh retains the current results in memory only. New searches require internet.
- Run supabase/tests/dealer_locator.sql against a populated test database as an administrator. It rolls back. Run DealerLocatorTest with Android instrumentation. Pass -e liveDealers yes to exercise a signed-in test account, public city searches, geocoding, map tiles and a foreground fix check. The test does not send device coordinates to FarmEasy, call businesses, or start turn-by-turn navigation.
