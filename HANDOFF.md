# CommonGround — handoff for continuing the pro-upgrade work

You are Claude Code running in the Android Studio terminal on the developer's machine,
with their Android phone connected. This file is the handoff from the cloud session that
did the work below. Read it, then help continue.

## Where things stand

- **Branch:** `pro-upgrade`, open as **PR #2 → main**. Everything below is committed here.
- **CI:** `.github/workflows/android.yml` runs `assembleDebug`, `testDebugUnitTest`, `lintDebug`
  on every push, and is **green**.
- The app was only ever **compiled on CI** — never run on a device. On this machine you
  *can* build locally and install to the phone, so the first job is to run it and look.

## Build & test on the connected phone

```sh
./gradlew installDebug            # build + install onto the connected phone
./gradlew testDebugUnitTest       # unit tests (Backoff, message merge, recovery key)
./gradlew connectedDebugAndroidTest   # instrumented tests (needs the phone)
./gradlew lintDebug               # lint
adb logcat --pid=$(adb shell pidof -s tz.co.commonground)   # watch for crashes
```

- App id is `tz.co.commonground` (gradle property `cg.applicationId`).
- API base URL is the gradle property `cg.apiBaseUrl` in `gradle.properties` (defaults to a
  dev `http://…:8000/`). A **release** build needs `https` + a real domain.
- First pass: install, sign in, and eyeball the **redesigned login** and the **purple theme
  in both light and dark**, then work an item from "Remaining work".

## Conventions to keep

- **Swahili parity:** every user-facing string lives in BOTH `res/values/strings.xml` and
  `res/values-sw/strings.xml`, kept at equal count. Add to both.
- **Encryption:** text uses a v2 sealed payload (`"\u0001"` + JSON) carrying `senderId`,
  `mid`, `replyTo`; the opener verifies the sender and drops duplicate `mid` (replays).
  See `e2ee/E2ee.kt`, `e2ee/SealedPayload.kt`. The "harden current scheme" path was chosen —
  not Signal/MLS.
- **Theme:** brand purple `#6554D9`; light/dark `ColorScheme`s in `ui/theme/Theme.kt` +
  `Color.kt`; dynamic (wallpaper) color is **off on purpose**.
- **Backend:** the Django `CommonGround` server is **not in this repo**. Features marked
  "needs backend" below depend on new server endpoints (see PR #2's description for the list).
- Keep commits focused, push to `pro-upgrade`, keep CI green.

## Remaining work

Status after the overnight client pass (each item below is a commit on this branch; the
list is ordered as it was handed over).

### Needs the CommonGround backend (not doable in the app alone)
- FCM push to wake a closed app (messages + incoming calls).
- Message scroll-back (server returns only the latest 100; no paging).
- Call log (missed/incoming/outgoing).
- Server admin: make/remove admin, edit group name·photo·description, "only admins can
  send/edit", approve join requests.
- Privacy fields: last seen, online visibility, read-receipt toggle, photo/about visibility,
  who-can-add-to-groups.
- Hashed contact matching (server matches on hashes).
- Short-lived TURN credentials; https + domain for release.
- **Message edit and pin**: no endpoints in the app. Edit must re-seal the payload, so it
  needs a server contract first.
- **Group video on an SFU** (LiveKit or mediasoup): needs the media server and a token endpoint.
- **Community events: create and RSVP**: the app only lists events (`GET api/v1/events/`) and
  shares them into chats.
- **Stories: "Viewed by"**: no viewers endpoint.
- **Server events the client now handles but the server may not send yet**:
  `message.reactions` (`message_id`, `reactions`) and `message.deleted` (`message_id`).
  Without them, reactions and deletes only appear after a reload.
- **Server kind for video**: video is sent as an encrypted `video` message
  (`kind=video`, sealed type `video`). Confirm the upload endpoint accepts it.

### Client-side features
- Messages: ✅ @mentions in groups · ✅ link previews (fetched on the phone; private and
  local addresses refused; no session cookie) · ✅ forward photos, voice notes and files ·
  ✅ live reactions and deletes over the chat socket (needs the server events above).
- Media: ✅ thumbnails (server `thumb_url`) and full-screen photo view · ✅ upload progress ·
  ✅ in-app video playback (Media3 1.11.1; encrypted video is decrypted to cache first) ·
  ✅ video send: pick, trim (max 2 minutes), re-encode to 720p, 25 MB limit.
- Invites: ✅ QR code shown in the invite dialog · ✅ join by scanning a QR code (CameraX
  1.7.0 with ZXing decode on the phone).
- Stories: ✅ default audience remembered on the phone (followers / close friends only) ·
  ✅ posting runs in a WorkManager worker (retries network and 5xx, six tries max).

### Phase 2 tidy-up
- Merge the 4 WebSockets (chat, alerts, presence, calls) into one connection. Blocked on a
  server endpoint that multiplexes them; they already have backoff and catch-up.

### Phase 5 engineering quality
- ✅ `lifecycle-runtime-ktx` 2.11.1 and `activity-compose` 1.13.1, bumped together.
- ✅ Lint errors from the bump fixed (`LocalActivity`; Media3 `@OptIn`, with one scoped lint
  suppression in `app/lint.xml` for the two video files).
- ✅ Unit tests: mentions, link previews, QR matrix and decode, upload progress writer,
  sealed payload wire names, replay and sender checks (36 tests in total).
- ✅ Instrumented test on the device: the mention picker (`MentionSuggestionsTest`).
- Not started: move screens to ViewModels + repositories + Navigation Compose with Hilt.
  This touches most of the ~20k lines and needs a plan, not an overnight pass.
- Not started: crash reporting. It needs a choice of service (Crashlytics or Sentry) and an
  account. Note that a third-party crash reporter would send stack traces off the phone in an
  end-to-end encrypted app.

## Already done (phases 1–3 + the high-value slice of 4–5)

Session persistence + token refresh + identity by server id; two-step sign-in with recovery
codes; complete sign-out; encrypted on-device message store with backups excluded; replies
sent properly; read-only-while-on-screen; real app id; in-app account deletion; send outbox;
backoff + catch-up; foreground call service with full-screen ringing + ICE restart; chat &
community paging; per-chat safety codes + "code changed" banner; recovery-key backup; sealed
sender/mid + key rotation on member leave; remove group member; join by invite link + deep
link; blocked-contacts list; in-app 2FA management; MessagingStyle notifications with Reply /
Mark-as-read + mono icon; image cache; "Show message preview" privacy toggle; the purple
light/dark theme; the redesigned login screen; and the last hardcoded-string / first-launch-
language i18n fixes.

---

## Feature backlog — build specs (the "make it loved" list)

Build these on-device (they need a phone to judge). Each is client-side unless marked
**[needs backend]**. Keep Swahili parity and the conventions above.

### Already added by the cloud session (verify on device)
- **Swipe-to-reply** (overnight pass): drag a message right past 64dp to reply. `charScreen.kt`
  `MessageBubble`. Not yet tried by hand on the phone.
- **Add by QR code** (overnight pass): account page has "Show my QR code"
  (`commonground://user/<username>`); Chats menu has "Scan QR code" that opens a direct chat for a
  contact code or joins for an invite. `ContactQr.kt`. Scanning needs a second phone or screen.
- **Inline translation** (overnight pass): long-press → Translate. ML Kit, Swahili ⇄ English,
  on-device. Dependency is `com.google.mlkit:translate:17.0.3` (the spec's `translation` name was
  wrong). `Translate.kt`. Verified on the phone by `TranslateDeviceTest`.
- **Data saver** (Settings → Storage → "Use less data"): photos don't auto-download on mobile
  data; the bubble shows "Tap to load photo"; on Wi-Fi they always load. Code:
  `data/local/DataSaverStore.kt`, `ChatMedia.kt` `PhotoBubble`, toggle in `SettingsStoragePage`.

### Client-side, highest value
- **Inline translation (Swahili ⇄ English).** Add `com.google.mlkit:translation:17.0.3`. On a
  message's long-press menu add "Translate"; download the on-device model on first use (show a
  tiny spinner), then show the translated text under the original with a "Translated" tag and a
  "Show original" toggle. All on-device — no server, no plaintext leaves the phone. Cache the
  per-message result in memory.
- **Swipe-to-reply.** In `charScreen.kt`, wrap each message row in a horizontal-drag detector
  (`pointerInput` + `detectHorizontalDragGestures`, threshold ~64dp, animate the row, show a
  reply arrow). On release past threshold call the existing `onReply(message)` (it sets
  `replyingToMessage`). Reply sending already works via `ChatOutbox.send(..., replyRef)`.
- **Biometric chat lock.** Add `androidx.biometric:biometric:1.2.0-alpha05`. A per-app lock
  (Settings → Privacy): when on, show `BiometricPrompt` on app resume before revealing content.
  Store the on/off in a device pref; never store any secret. (Can't be tested on CI — needs a
  device with a fingerprint.)
- **Scheduled messages.** Long-press the send button → pick a time. Persist the pending message
  locally and use `WorkManager` to fire at the time, then send through `ChatOutbox`. Show a
  "Scheduled" area in the chat.
- **Saved / Message yourself.** A local notes space (or a self-conversation) for text, links and
  files sent to future-you. Reachable from the chats overflow menu.
- **Add by QR code.** Add `com.journeyapps:zxing-android-embedded` (or ML Kit barcode). Show a QR
  of the user's username/id on their profile, and a scanner that opens the scanned contact.
- **View-once photos.** A toggle on the image picker; mark the media view-once; after it's opened
  once, replace it with a "Opened" state. **[needs backend]** for true enforcement across devices.

### Delight
- Stickers + custom packs, GIF search (needs a provider key — Tenor/Giphy), bigger animated
  reactions, a photo editor (crop/draw/text/blur) before sending, instant round video messages.

### Needs the CommonGround backend
- **Channels / broadcast** (follow a business/church/school one-to-many).
- **Money in chat** (M-Pesa / Tigo Pesa / Airtel Money): send/request in a conversation, receipt
  bubble, split. Integrate a provider API server-side.
- **Voice-note transcription** (unless done fully on-device), **group video on an SFU**
  (LiveKit/mediasoup), **call links**.
