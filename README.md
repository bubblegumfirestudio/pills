# Daydose

A free medication reminder with blood pressure logging for Android.

- Unlimited medications, reliable exact-time alarms, Taken / Snooze / Skip from the notification
- Full-screen dose alarm over the lock screen (never shows ads)
- Refill tracking with low-supply warnings
- Blood pressure log with ACC/AHA categories and trend chart
- Adherence calendar, streaks, and a CSV report to share with your doctor
- All data stays on the phone

## Build

Kotlin + Jetpack Compose, Room, no server. `./gradlew assembleDebug` builds a debug APK.
Every push runs `.github/workflows/android.yml`, which runs tests and builds a signed release
bundle (`.aab`) for Google Play plus a debug APK, both downloadable from the run's Artifacts.
Signing uses the repository secrets `UPLOAD_KEYSTORE_BASE64`, `UPLOAD_STORE_PASSWORD`,
`UPLOAD_KEY_ALIAS` and `UPLOAD_KEY_PASSWORD` (an upload key; Play App Signing holds the app key).

Fonts: Manrope and Inter, SIL Open Font License 1.1 (see `FONT_LICENSE_OFL.txt`).
