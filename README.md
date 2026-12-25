# Fair Biller for Android

A billing app for small stalls at fairs and markets, made to be easy for older people: big buttons, bright colors, few words and one step at a time.

**[Download the latest APK](https://github.com/ChiragBangera/fair-biller/releases/latest)**

<p>
<img src="docs/screenshots/sell.png" width="150" alt="Sell screen with one large colored tile per item">
<img src="docs/screenshots/price.png" width="150" alt="Price screen with a large keypad and recent prices">
<img src="docs/screenshots/bill.png" width="150" alt="Bill screen with the total and Cash and QR buttons">
<img src="docs/screenshots/qr.png" width="150" alt="UPI QR code for the exact amount">
<img src="docs/screenshots/sales.png" width="150" alt="Today's sales split into cash and UPI">
</p>

Fair Biller is a native Kotlin and Jetpack Compose app for one vendor on one phone. It runs on Android 8.0 and newer. There is no login, subscription, hosted service or internet permission.

## At the stall

1. Install the APK from [Releases](https://github.com/ChiragBangera/fair-biller/releases/latest). Android may ask you to allow installs from your browser. It upgrades version 1 and keeps its items, bills and settings.
2. **Sell** opens first. Tap **Add item**, type its name and, if you like, take a photo of it. Each item gets its own color and place.
3. Tap an item and enter the price. Recent prices for that item appear as buttons. Tap **Add**.
4. Tap the green bar to see the **Bill**. Tap a line to change or remove it. **Discount** and **Customer** are optional. To fix a paid bill, open it from **Bills** and tap **Edit bill**: change items, add items, discount, customer, event or payment. **Delete bill** asks first and removes it from Bills and Sales; a deleted bill number is never given out again. The bill number, date and time stay the same when editing.
5. Tap **Cash**, take the money and tap **Money received**. If the customer needs change, tap what they gave under **Giving change?**: the exact bill (when it is whole rupees) or any amount made with the fewest Indian notes needed to cover it (₹10, ₹20, ₹50, ₹100, ₹200 and ₹500 notes; there is no ₹2,000 note). For a ₹590 bill that is **₹590, ₹600 (₹500 + ₹100), ₹700 (₹500 + ₹200) and ₹1,000 (₹500 + ₹500)**. Tapping one shows **No change** or **Give back ₹X**; tap it again or **Clear** to reset. The helper only shows the change; **Money received** still saves in one tap. Or tap **QR**, let the customer scan, check your bank app and tap **Money received**. The first time, **QR** asks for your UPI ID.
6. Tap **Share on WhatsApp** to send the bill, or **Next customer** to go on.

**Bills** lists every paid bill, with **Find** for search, dates and events. **Sales** shows today's total split into Cash and UPI. **More** has other dates, events, breakdowns by event, item, item and rate, day or month, and PDF export. Weeks start Monday.

**Menu** on the Sell screen has search, item changes, the event, **Share app** and settings. **Share app** opens the phone's share list with a link to the latest release, so a friend can download Fair Biller. The event stays selected until you change it; in **Event**, the pencil beside an event lets you change its name or remove it. Renaming an event also updates saved bills with that event, while their bill numbers stay the same. Removing an event keeps its old bills and they can still be found in filters. **Settings → Item groups** adds optional groups above the items.

Bill numbers use the shop, event, year and a count. Lakshmi Stores at Winter Fair in 2026 starts at `LS-WF-2026-0001`. The count starts again for each shop, event and year. A part is left out if its name is blank, and bills made before version 2.1 keep their old number. The last count is remembered, so deleting a bill never reuses its number.

An unfinished bill is saved on the phone and is still there if the app closes. Back never deletes it.

## WhatsApp

**Share on WhatsApp** is on every paid bill. If the bill has no number, the app asks for one and keeps it. Use a ten-digit Indian mobile number, or + and the country code.

It opens that customer's chat with the bill's PDF attached and the bill written out below it. You tap Send. This uses a WhatsApp setting that is not documented, so if WhatsApp doesn't know the number it may ask you to pick the person. In that case tap **Send as text** at the bottom of the bill, which opens a chat with any number using [WhatsApp click to chat](https://faq.whatsapp.com/5913398998672934/). **Share PDF** opens the phone's own share list, for any other app.

The app tries WhatsApp, then WhatsApp Business, then the phone's share list. It never sends anything by itself and needs no contacts permission.

## Updates

Once a day, when it is opened with internet, the app looks for a newer version in this project's [Releases](https://github.com/ChiragBangera/fair-biller/releases). If there is one, **Update ready** appears on the Sell screen between sales. Tap **Update**, then confirm in Android. **Later** hides it for a day. **Settings → Check for update** looks right away.

- The first time, Android asks you to turn on **Allow from this source** for Fair Biller. Google Play Protect may also offer to scan the app.
- The download must match the SHA-256 that GitHub lists, and Android only accepts updates signed with the same key.
- Versions before 2.1 have no updater, so install 2.1 by hand once.

Checking for updates is the only time the app uses the internet itself. It sends no bills, items or customer details. Everything else works offline.

## Payment and data limits

The app generates the UPI QR on the phone with the receiving UPI ID, payee, unique reference, INR and exact amount. It does not connect to a bank or enforce the amount in another app. Check your own bank for the full credit before saving. The customer's payment app may need connectivity. See [Google Pay's UPI verification guidance](https://developers.google.com/pay/india/api/android/in-app-payments).

Bills and setup are in app-private SQLite. Item photos are shrunk and kept in private storage too. Clearing data, losing the phone or uninstalling can lose the records. Save reports outside the app for recordkeeping. PDFs cannot restore a database.

## Project

- `Model.kt` covers integer-paise calculations, reporting and UPI payloads. Whole-bill discounts are allocated across item lines by largest remainder so both reports reconcile.
- `Ledger.kt` manages app state, settings and finalized bill snapshots. Each payment reference can be inserted once.
- `Catalog.kt`, `Entry.kt`, `Review.kt` and `Payment.kt` are the Sell, price, Bill and payment screens. `Paid.kt` and `WhatsApp.kt` finish and send a bill. `Records.kt` and `Pdf.kt` cover Bills, Sales and documents. `Photos.kt` handles item photos.
- `Updates.kt` checks for, verifies and opens new versions.
- `Design.kt` holds the colors, sizes and shared controls.

Use JDK 21 with Android SDK platform 36. Set `ANDROID_HOME` or the local SDK path in `local.properties`.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:assembleRelease
```

The device tests need a connected Android emulator or test phone and use the separate debug application ID. The local release signing key and its password file are in the ignored `signing/` directory. Keep that directory private and backed up separately. Future in-place upgrades require the same key and an increased version code. A checkout without these files builds an unsigned release. Distribute only the signed APK. For the in-app updater, tag releases `v` plus the version name and attach exactly one APK.

## License

Fair Biller is free software under the [GNU General Public License v3.0](LICENSE). You may use, change and share it. If you share a changed version, share its source under the same license. It comes with no warranty.

DM Sans is bundled under the [SIL Open Font License](docs/DM-Sans-LICENSE.txt).
