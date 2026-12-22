# Android design note

How the Android app looks and behaves on a recent Pixel (Android 16 and 17),
and why. The aim is the feel of the Pixel Buds experience: controls where
they are fastest, nothing on screen that is not useful at that moment.

## Principles

- **Only when useful.** No permanent notification. A notification appears
  while there is something to follow (the case charging) or something to act
  on (a bud running low), or when the user asks for it.
- **System surfaces first.** Quick Settings tile, widgets, the connect sheet
  and the notification come before the app screen. The app screen is for
  settings and the full picture.
- **Honest state.** Show only what the earbuds report. Where two situations
  look the same to the phone, say so instead of guessing (see Device state).

## Material 3 Expressive

The app uses `MaterialExpressiveTheme` with the expressive motion scheme
(spring-based spatial and effects specs) and the wallpaper's dynamic colors.
Components:

- Large flexible top app bar with the device name, on one line, and its state
  as subtitle.
- One hero card on the app screen: the illustration with the three battery
  rings under it, so batteries, listening mode and level need no scrolling.
- The noise-cancelling level shows only in noise cancelling, on the app
  screen and in the quick view.
- Settings groups have text headers and end with About (version, source code,
  non-affiliation note). A row has a second line only for a consequence.
- Connected button group (`ToggleButton` with `ButtonGroupDefaults`
  connected shapes) for the listening mode: one choice of three, the
  replacement for segmented buttons.
- Stepped `Slider` (1–5) for the noise-cancelling level.
- Determinate circular progress indicators as battery rings.
- `LoadingIndicator` while connecting; a `MaterialShapes` cookie shape behind
  the device illustration.
- Edge-to-edge, light and dark, predictive back (the settings screen shrinks
  and follows the back gesture; `enableOnBackInvokedCallback`).

## Background presence (Companion Device Manager)

The app associates the paired earbuds with `CompanionDeviceManager.associate`
and asks to observe their presence
(`startObservingDevicePresence(ObservingDevicePresenceRequest)` on Android 16,
by address before). While the earbuds are connected the system binds
`PresenceService` (a `CompanionDeviceService`), which receives
`onDevicePresenceEvent(EVENT_BT_CONNECTED / EVENT_BT_DISCONNECTED)` and keeps
the process alive. The control channel then needs no foreground service and
no notification. The association survives reboots; the boot receiver re-arms
observation as a safety net.

Without the association (the user declined, or the device lacks the feature)
the app falls back to a connected-device foreground service whose
notification sits on a minimised channel.

Companion apps are also exempt from the background activity-start limits,
which is what lets the connect sheet appear.

## Connect sheet

Modelled on the Pixel's Fast Pair "device connected" half sheet: when the
earbuds connect, a bottom sheet slides up with the illustration, left, right
and case battery and the listening-mode buttons. It dismisses itself after
8 seconds (any touch restarts the countdown), on swipe, on Done, or when
the earbuds disconnect. It is not shown over the app itself. It can be
turned off in Settings and needs background presence.

## Live Updates

Android 16 (QPR1 on) promotes some ongoing notifications to Live Updates:
expanded at the top of the shade and on the lock screen, with a status bar
chip. The rules (developer.android.com, *Live Updates*):

- `POST_PROMOTED_NOTIFICATIONS` in the manifest; request promotion with
  `EXTRA_REQUEST_PROMOTED_ONGOING`.
- Ongoing, with a title; standard, BigText, Call or `ProgressStyle`; not
  colorized; no custom views; not a group summary; channel not
  `IMPORTANCE_MIN`.
- For ongoing, user-initiated, time-sensitive activities. Not for quick
  access to app features (that is what tiles and widgets are for), ambient
  information or alerts. Do not repost a Live Update the user dismissed.
- The chip shows the small icon and `setShortCriticalText` (up to about
  7 characters show whole; the chip is at most 96 dp wide).
- The user can turn Live Updates off per app
  (`NotificationManager.canPostPromotedNotifications()`); the app links to
  `Settings.ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS`.

What OpenBuds does:

| Setting | Notification |
|---|---|
| Off | None. Low-battery alerts still post once. |
| While the case charges (default) | A `ProgressStyle` Live Update with the case charge while it charges; nothing otherwise. A one-off high-priority alert when a bud or the case drops to 20 % and 10 %. |
| Always while connected | An ongoing notification with the mode in the chip and mode actions. This is the user's explicit choice; the system may still decline to promote it. |

The chip carries the listening mode (`ANC`, `Aware`, `Off`). A dismissed
status notification stays away until the earbuds reconnect. On Android 15
and earlier the same notification posts as a normal ongoing notification
with a plain progress bar.

Caveat: the case charging flag is the first byte of the battery entry, which
the protocol notes still mark as a hypothesis. If it proves wrong the
default policy simply shows nothing.

## Quick Settings tile

- Label: the listening mode; subtitle: the lower bud level and the case
  (`80% · Case 60%`); icon: the mode; state active for noise cancelling or
  transparency, inactive for off or when disconnected.
- Tap: cycles noise cancelling → transparency → off (default), or toggles
  noise cancelling and transparency (Settings). Disconnected: connects.
- Long press: the quick view. `QuickViewActivity` declares
  `ACTION_QS_TILE_PREFERENCES`, so a long press opens it instead of App
  info. Only system tiles may draw a dialog over the shade (a tile's
  `showDialog` collapses the shade too), so the shade collapses and a
  panel draws over the screen below, styled as a system layer: the screen
  blurred (32 dp) and dimmed 0.3, or dimmed 0.6 when Android has blur off;
  the panel drops in from above (350 ms, emphasized decelerate) and lifts
  away on close (200 ms); 28 dp corners, at most 412 dp wide. It shows
  batteries, mode buttons, noise-cancelling level, Pause when removed and
  game mode, Take control here when the controls are elsewhere, Open
  OpenBuds (main screen) and Done. A tap outside closes it. It holds the
  controls while visible, like the app screen; the connect sheet does not
  open over it or over the open shade.
- Freshness: a normal tile on purpose. The system starts it listening each
  time the shade opens, and that counts as a visible screen of the app: the
  control channel is taken when free, the state read from the earbuds,
  every change rendered while the shade stays open, and the channel let go
  15 s after it closes. An active tile was rejected: SystemUI does not
  call `onStartListening` for it when the shade opens, only after the
  app's `requestListeningState`, so it could not read on a look. It keeps
  no value of its own.

## Devices card

- This phone's row has Disconnect: the earbuds' own disconnect (`0b 81`)
  with the phone's entry, since Android has no public call that drops one
  audio device. When another device is connected a dialog says it takes over
  the audio first. When the phone's entry cannot be matched (by the adapter
  name), the button opens the Bluetooth settings instead.
- "Switch audio to <device>" when one other device is connected and not
  playing: pauses here with the pause media key and runs the switch
  sequence (shown only once a sequence is proven).

## Widgets (Glance)

- **Small** (2×1, resizable to 2×2): a mode toggle button with the mode icon
  and the battery line. Tap the button to cycle, the rest to open the app.
- **Medium** (4×2): left, right and case battery rings, the three mode
  buttons, and the noise-cancelling level with − and + at the taller size.
- `GlanceTheme` dynamic colors, `widgetBackground`, 24–28 dp corners, the
  selected mode as a squarer filled shape (expressive shape morph, static).
- Rings are white bitmaps tinted with theme colors, so light and dark both
  work.

## Device state

| State | What the phone sees | Icon |
|---|---|---|
| Disconnected | No control channel. Case closed, out of range and Bluetooth off look the same. | closed case |
| In the case | Connected, both buds report battery `ff` (the case is open) | open case |
| Left only / right only | Connected, one bud reports a level, the other `ff` | one bud |
| Both | Both buds report a level | two buds |

The case lid itself is not reported: "open" is inferred from the connection.
In-ear detection is not observable (entry 47 and push `01 bc` turned out not
to be in-ear flags), so "in use" means "out of the case".

## Transparency during calls

On by default, with a second switch for pausing media. Two callbacks, no
phone or microphone permission: `AudioManager.addOnModeChangedListener`
reports `MODE_IN_CALL` (phone) and `MODE_IN_COMMUNICATION` (VoIP: Meet,
Zoom, Slack, WhatsApp...), and `registerAudioRecordingCallback` reports any
app recording from a user-facing source (hotword detection excluded). After
3 s the buds switch to transparency and playing media pauses; 5 s after the
microphone is released the previous mode comes back, unless the user
changed it meanwhile, and media resumes only if OpenBuds paused it. OpenBuds
pauses by taking transient audio focus and resumes by releasing it; it does
not ask for notification access, which would get the app blocked by Play
Protect when installed from a file. The
same behaviour exists on macOS. Not yet checked on hardware: whether the
firmware already changes mode on calls by itself.

## Battery

No polling, no alarms, no wake locks, no foreground service while
disconnected. Design and measurements: `docs/design/android-power.md`.

## References

- Material 3 Expressive button groups:
  <https://developer.android.com/develop/ui/compose/components/button-group>
- `ButtonGroup` API:
  <https://developer.android.com/reference/kotlin/androidx/compose/material3/ButtonGroup.composable>
- Live Updates: <https://developer.android.com/develop/ui/views/notifications/live-update>
- Progress-centric notifications (Android 16):
  <https://developer.android.com/about/versions/16/features/progress-centric-notifications>
- Companion Device Manager:
  <https://developer.android.com/reference/android/companion/CompanionDeviceManager>,
  `CompanionDeviceService`:
  <https://developer.android.com/reference/android/companion/CompanionDeviceService>
- Quick Settings `TileService` (`ACTION_QS_TILE_PREFERENCES`):
  <https://developer.android.com/reference/android/service/quicksettings/TileService>
- Fast Pair sheets and battery UI: 9to5Google, *Android Fast Pair redesign*
  (2021) <https://9to5google.com/2021/04/13/android-fast-pair-redesign/>;
  Android Authority, *Google Fast Pair UI change for TWS earbuds*
  <https://www.androidauthority.com/google-fast-pair-ui-change-tws-earbuds-3579127>
- Glance widgets: <https://developer.android.com/develop/ui/compose/glance>
- Predictive back: <https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture>
- Icons: Material Symbols Rounded (Apache License 2.0), converted to vector
  drawables. Device and state artwork is original.
