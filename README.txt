MOBA COMPANION 1.0.49 — ACADEMY DATA UPDATE

This is the complete Android Studio project with the Academy catalog enhancement applied.

WHAT CHANGED
- Added an MLBB Academy catalog panel to the existing Meta screen.
- Added searchable equipment, emblem talent, and battle spell entries.
- Uses the independent Rone Arena public API endpoints:
  /api/academy/equipment/expanded
  /api/academy/emblems
  /api/academy/spells
- Reuses the app's existing mirror selection, request pacing, disk cache, and stale-cache fallback.
- The catalog loads automatically when the Meta tab opens and can be manually refreshed.
- Existing hero rankings, counters, compatibility, build guides, collection, packs, quests, profile, and trading code are retained.

DATA AND ATTRIBUTION
Rone Arena is a community-maintained, unofficial Mobile Legends: Bang Bang data API. It is independent of Monkeyplay / mpmlbb.com. This update does not scrape Monkeyplay or reuse its private/proprietary content. API availability and upstream game data accuracy are not guaranteed. The app displays the source label in the Academy panel.

BUILD
Open the project root in Android Studio and allow Gradle sync. The repository's GitHub Actions workflow can also build the APK when the required repository secrets are configured. This ZIP does not contain private Firebase configuration or signing credentials.

IMPORTANT
The uploaded project did not include gradlew, gradlew.bat, or gradle-wrapper.jar. Use Android Studio's Gradle integration or restore the wrapper from the repository's existing setup before using command-line Gradle.


MOBA COMPANION 1.0.49 — PERSONAL META + ESPORTS UPDATE

ADDITIONS IN THIS UPDATE
- Added a Pro Esports Hub inside the existing Meta screen.
- Added MPL Indonesia, Philippines, Malaysia and Cambodia league selectors.
- Added published team standings: rank, match record, points and game record.
- Added match schedules, series length, status, published scores and round labels when available.
- Added an esports-specific five-minute local cache freshness window; stale saved data remains available if the service is offline.
- Existing Meta hero rankings, hero detail, counter matchups, synergies, lane builds, Academy equipment, emblem talents, battle spells, card collection, packs, quests, trading and profile systems are retained.

DATA APPROACH
- Uses the independent Rone Arena public API. It does not scrape Monkeyplay or copy Monkeyplay's proprietary database, source code or artwork.
- Esports information is sourced by Rone Arena from the official MPL league websites for ID, PH, MY and KH.
- This project is unofficial and is not affiliated with or endorsed by Moonton. Upstream availability, completeness and update timing are not guaranteed.
- Schedule and standings data are shown only when the upstream API publishes them. Unplayed match scores remain blank.

BUILD / VALIDATION NOTES
- The supplied original project does not include gradlew, gradlew.bat or gradle-wrapper.jar.
- The model source file was syntax-checked with the Kotlin compiler. A full Android Gradle build could not be run in this environment because Gradle and the Android build environment are not installed. Open in Android Studio and allow Gradle sync before installing.
- No private Firebase configuration, signing keystore or credentials have been added.
