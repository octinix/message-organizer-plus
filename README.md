# Message Organizer+

An SMS app for Android that sorts your texts and keeps track of the money and bills in them. Built for India, where most texts come from banks, shops and services, and as a replacement for SMS Organizer, which Microsoft is retiring in January 2027.

Everything runs on the phone. There are no accounts, no servers and no ads, and the app does not even ask for internet access. Your messages never leave the phone, except in the backups you choose to make.

<p>
  <img src="screenshots/inbox-personal.png" width="200" alt="Personal tab">
  <img src="screenshots/inbox-transactions.png" width="200" alt="Transactions tab">
  <img src="screenshots/finance.png" width="200" alt="Finance">
  <img src="screenshots/reminders.png" width="200" alt="Reminders">
</p>

## Install

The app is not on the Play Store yet. A Play Store listing will come later; until then:

1. Download the APK from the [latest release](https://github.com/octinix/message-organizer-plus/releases/latest).
2. Open it on your phone and allow installing from that source when Android asks.
3. Open Organizer+ and set it as the default SMS app. Android only lets the default SMS app send, receive and delete texts.

Your texts stay in the phone's own message store, so you can switch back to another SMS app at any time.

Requires Android 10 or later. This is an early release: expect rough edges, and please report what you find in [Issues](https://github.com/octinix/message-organizer-plus/issues).

## Features

### Sorted inbox

- **Personal, Transactions and Promotions** tabs, decided from the sender's header (such as `VM-SNRBNK-S`) and the text itself.
- **Starred** tab for messages you want to keep.
- Move a single message or a whole sender to another tab, and the app remembers it.
- Rename senders, so `JD-MTRCRD-S` shows as the name you give it.
- Unread counts on each tab, an "Unread only" filter, mark all as read, and search.
- Block senders. Promotions arrive quietly unless you turn their notifications on.

### OTPs

- The code is picked out of the text and shown large in the notification, with **Copy** and **Delete** buttons.
- Option to hide the code on the lock screen.
- Option to delete OTP messages automatically after 24 hours or 7 days. Starred ones are kept.

### Finance

- Bank balances, credit cards, debit cards and wallets, read from your bank texts.
- Amounts stay hidden until you tap **Show** and unlock with your screen lock.
- Spent and received this month, split by category: Food, Groceries, Shopping, Travel, Fuel, Bills, Entertainment, Health, Transfers, Cash and Other. Change the category of a merchant once and it sticks.
- Monthly budgets per category, with alerts at 80% and 100%.
- Card dues with "Due in N days" and overdue markers.
- **FASTag** balance per vehicle, today's tolls, low-balance alerts and Annual Pass support.

### Reminders

- Made from your texts: electricity and other bills, credit card dues, mobile plan expiry, train journeys from PNR texts, and parcel deliveries.
- Alerts before the due date, with Snooze, Dismiss, Mark paid and Open message.
- A history of past reminders.

### Messaging

- Dual SIM: a default SIM for sending, and each conversation remembers its own.
- Delivery reports.
- Quick replies you can edit.
- Send later: schedule a text for a set time.
- Contacts show by name, with coloured initials.

### Report spam to TRAI (1909)

- Optional and off by default. When turned on, texts received in the last 7 days get a **Report to TRAI** item in their menu.
- It fills in the complaint in the format 1909 expects and shows it to you before anything is sent. You can block the sender in the same step.

### Backups

- Back up to a zip or XML file, or automatically to a folder you pick. Google Drive works as a folder through the system picker.
- Restore from a backup file. Restoring only adds missing messages; it never deletes anything.
- Settings, stars, sender names and reminders are also saved by Android's own backup to your Google account, when that is on.

### Themes

Eleven themes, each with light and dark modes (or follow the system).

| | | | |
|:---:|:---:|:---:|:---:|
| <img src="screenshots/themes/classic.png" width="180"><br>Classic | <img src="screenshots/themes/material-tonal.png" width="180"><br>Material tonal | <img src="screenshots/themes/passbook.png" width="180"><br>Passbook | <img src="screenshots/themes/swiss-type.png" width="180"><br>Swiss type |
| <img src="screenshots/themes/oled-night.png" width="180"><br>OLED night | <img src="screenshots/themes/marigold.png" width="180"><br>Marigold | <img src="screenshots/themes/bento.png" width="180"><br>Bento | <img src="screenshots/themes/clay.png" width="180"><br>Clay |
| <img src="screenshots/themes/dual-sim-dense.png" width="180"><br>Dual SIM dense | <img src="screenshots/themes/gallery.png" width="180"><br>Gallery | <img src="screenshots/themes/receipt.png" width="180"><br>Receipt | |

## More screenshots

| | | |
|:---:|:---:|:---:|
| <img src="screenshots/chat.png" width="240"><br>Chat with quick replies | <img src="screenshots/bank-chat.png" width="240"><br>Bank texts | <img src="screenshots/inbox-promotions.png" width="240"><br>Promotions |
| <img src="screenshots/settings.png" width="240"><br>Settings | <img src="screenshots/theme-picker.png" width="240"><br>Theme picker | <img src="screenshots/otp-notification.png" width="240"><br>OTP notification |

All names, numbers and amounts in the screenshots are made up.

## Coming next

Planned, in no fixed order:

- Play Store release.
- MMS: receiving and viewing pictures first, then sending and group chats.
- Repeating scheduled messages.
- Live train status and parcel tracking from PNR and courier texts.
- Material You colours taken from your wallpaper.
- Fonts per theme.
- Editing and merging finance accounts.
- Google Drive backup that signs in directly, without the folder picker.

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
