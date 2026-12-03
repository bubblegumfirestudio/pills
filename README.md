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
Every push runs `.github/workflows/android.yml`, which tests, builds, and attaches the APK
to a pre-release on the repository's Releases page for easy phone installs.

Fonts: Manrope and Inter, SIL Open Font License 1.1 (see `FONT_LICENSE_OFL.txt`).
