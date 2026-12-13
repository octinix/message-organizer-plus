# Message Organizer+

An SMS app for Android that sorts your texts and keeps track of the money and bills in them. Built for India, where most texts come from banks, shops and services, and as a replacement for SMS Organizer, which Microsoft is retiring in January 2027.

Everything runs on the phone. Your messages never leave it, except in the backups you choose to make.

## What it does

- **Sorted inbox:** Personal, Transactions and Promotions tabs, decided from the sender's header and the text. Move a message or a whole sender and the app remembers it. Starred messages have their own tab.
- **OTPs:** the code is picked out of the text and can be copied in one tap.
- **Finance:** bank and card spends, balances and bills read from your texts, with categories you can change per merchant and monthly budgets per category.
- **Reminders:** bills, recharges and FASTag balances, with alerts before they are due.
- **Messaging:** dual SIM, delivery reports, quick replies, scheduled messages, blocking.
- **Report spam to TRAI (1909):** optional, off by default; sends a complaint about a received spam text to 1909 after you check it.
- **Backups:** to a file, or automatically to a folder you pick (Google Drive works through the system picker).
- **Themes:** several looks, light and dark.

## Requirements

- Android 10 (API 29) or later.
- The app has to be set as the default SMS app to send, receive and delete messages.

## Building

You need JDK 21 and the Android SDK (API 36).

```
./gradlew :app:assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/`.

A release build (`./gradlew :app:assembleRelease`) is signed only when a `keystore.properties` file sits at the repository root with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it the release APK is unsigned.

Tests:

```
./gradlew :core:test :app:testDebugUnitTest
```

## Layout

- `core/`: plain Kotlin, no Android. Sender parsing, tab classification, OTP extraction, transaction and bill parsing, reminders.
- `app/`: the Android app. Jetpack Compose UI, Room index of messages, sync with the system SMS store, notifications, backups.

## Licence

GPL-3.0. See [LICENSE](LICENSE).
