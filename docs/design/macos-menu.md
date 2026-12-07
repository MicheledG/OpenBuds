# macOS menu bar panel — design note

The macOS app lives in the menu bar. From 0.2.0 its panel follows the
system's own menu bar modules (Sound, Bluetooth, Control Center) on current
macOS, with a fallback for macOS 14 and 15.

## What we copy from the system

The reference is the Sound module of the menu bar with earbuds connected
([reference/system-sound-menu.png](reference/system-sound-menu.png), other
people's device names covered):

- A panel hanging right under its menu bar item, with a large corner radius
  and the Liquid Glass material; no arrow, no title bar.
- A bold title ("Sound"), then grey section headers ("Output").
- Rows with a 32 pt circular icon: accent blue when that row is the active
  one, grey otherwise. Battery shown inline as "100 %" plus a small capsule.
- A native slider: accent track, white knob.
- Thin separators, and a plain "… Settings…" row at the bottom instead of
  push buttons.

Control Center's noise control for headphones uses round icon toggles with a
label under each (Off, Transparency, Adaptive, Noise Cancellation), and the
headphones' own pane in System Settings uses a grouped form. Apple's guidance:
standard controls pick up Liquid Glass on their own, custom glass should be
used sparingly, and everything must still work with Reduce Transparency.

Sources:
[HIG — The menu bar](https://developer.apple.com/design/human-interface-guidelines/the-menu-bar),
[Adopting Liquid Glass](https://developer.apple.com/documentation/technologyoverviews/adopting-liquid-glass),
[WWDC25 — Meet Liquid Glass](https://developer.apple.com/videos/play/wwdc2025/219/) and
[Get to know the new design system](https://developer.apple.com/videos/play/wwdc2025/356/),
[Icon Composer](https://developer.apple.com/icon-composer/),
[Apple — listening modes on AirPods from the Mac](https://support.apple.com/guide/airpods/dev6d977ff21/web),
[Apple — Adaptive Audio](https://support.apple.com/104979),
[MacStories — AirBuddy](https://www.macstories.net/reviews/airbuddy-an-airpods-companion-for-your-mac/)
(a third-party companion: a status window with large device artwork and
per-bud battery, materials that follow the system theme).

## Before

| 0.1.0 | 0.1.0, floating | 0.1.2 | 0.2.1 |
|---|---|---|---|
| ![](reference/openbuds-0.1.0-panel.png) | ![](reference/openbuds-0.1.0-floating-panel.png) | ![](reference/openbuds-0.1.2-panel.png) | ![](reference/openbuds-0.2.1-panel.png) |

0.1.0 never activated the app, so the whole panel drew as an inactive window
(greyed out), and it could float away from the icon. 0.1.2 anchored a
popover, but the system still refused to activate the app, so the selected
mode and the level control kept the inactive grey: nothing showed which mode
was on. 0.2.1 fixed that, but mixed four text sizes (a 15 pt title, 13 pt
rows and headers, 11 pt captions) and wrapped "Pause When Removed" onto two
lines; 0.2.2 moves to the type scale below.

## The panel

| Light | Dark |
|---|---|
| ![](screenshots/panel-connected-nc-light.png) | ![](screenshots/panel-connected-transparency-right-in-case-dark.png) |
| ![](screenshots/panel-disconnected-light.png) | ![](screenshots/panel-not-paired-dark.png) |

The screenshots come from the snapshot tests
(`macos/Tests/OpenBudsUITests`), which cannot render the glass: they draw a
flat stand-in over a gradient.

- **Type scale.** As in the system's Sound and Bluetooth menus: the title
  13 pt bold, every row title, status line and menu row 13 pt regular,
  section headers 12 pt semibold in the secondary colour, and every caption,
  detail and hint 11 pt (`PanelFont` in `Components.swift`). Row titles stay
  on one line.
- **Window.** A borderless panel placed from the status item's frame: top
  edge 5 pt under the menu bar, left edge near the icon, kept on screen. It
  opens on mouse down on the menu bar item, like the system's modules, and
  closes on a second click on the item, a click outside, on Esc, and when
  another window takes the focus. Liquid Glass (`glassEffect`) on macOS 26 and later, the menu
  material before, an opaque background with Reduce Transparency.
- **Header.** Device name in bold, then a status row whose 32 pt icon is the
  presence symbol (see below), blue while connected. Connected: "Updated
  hh:mm" and a refresh button. Disconnected: the row is grey with "Not
  connected" and a **Connect** button (opens the Bluetooth link; the control
  channel follows). Not paired: a button to Bluetooth settings.
- **Battery.** One row per bud and the case: grey circle, name, percentage
  and capsule (green with a bolt while charging, red at 10 % or less). A bud
  in the case shows "In case".
- **Listening mode.** Three 40 pt round toggles with labels, Noise
  Cancellation, Transparency, Off (the order a long press cycles through).
  The selected one is accent blue. Drawn by hand so the selection shows even
  when the panel is not the key window.
- **Noise cancellation level.** A stepped slider 1–5 in the system slider's
  look, also drawn by hand for the same reason. It writes once, when the drag
  ends, with a trackpad tick at each step. Outside noise cancelling it is
  dimmed with a one-line reason.
- **Pause When Removed.** A switch showing the setting as the earbuds
  report it. Changing it writes to the earbuds and reads the state back, so
  the switch also follows a change made from another device. Shown once
  the earbuds have reported it.
  ![](screenshots/wearing-on-light.png) ![](screenshots/wearing-off-dark.png)
- **Devices.** While connected, as in the AirPods menu: "Switch Audio to
  <device>" when one other device is connected and not playing (it pauses
  here and runs the switch sequence; shown only once a sequence is proven),
  and "Disconnect", which closes this Mac's link. When another device is
  connected an alert says it takes over the audio first. Afterwards the
  panel shows Not connected with Connect.
- **Footer.** "OpenBuds Settings…" and "Quit OpenBuds ⌘Q" as menu rows.
- **Accessibility.** Every control has a label; the battery rows read as
  "Left, 90 percent, charging"; the selected mode carries the selected trait;
  the level slider is adjustable with VoiceOver.

### Permission needed

When pausing media during calls or resuming from the case is on but OpenBuds
may not press the play/pause key, a banner under the status row says so and
opens Privacy & Security at the right list (**Device Control and Data
Access** on macOS 27, **Accessibility** before). Settings › Earbuds shows the
same notice at the top.

![](screenshots/panel-permission-needed-light.png)

### Right-click menu

Right-click or Control-click on the menu bar item opens a standard menu, as
other menu bar apps do: Toggle Panel; About OpenBuds; Check for Updates…;
Settings… ⌘,; Quit OpenBuds ⌘Q. Check for Updates reads the project's
GitHub releases (only `macos-v*` tags, no drafts or prereleases) and either
says the app is up to date or names the newer version with **Update Now**:
the app downloads the release zip, checks its SHA-256 and that the new
bundle meets this app's designated requirement, swaps the bundle and
relaunches (the panel reopens if it was open). If the release has no zip, it
offers the releases page and names the Homebrew command; if the list cannot
be read, it offers the releases page. Whenever the bundle on disk changes
(Homebrew, a manual copy), a file-system event makes the app relaunch into
the new version, after the call if one is active.

### No flicker

Pushes arrive in bursts (a mode change sends `06 01`, then the app reads the
state). The menu now:

- coalesces updates for 250 ms and publishes only real changes;
- applies a write at once (the control moves when clicked) and ignores state
  answers that still show the old value until the earbuds confirm it or 3 s
  pass;
- keeps the shown values during a refresh instead of a loading state;
- touches the menu bar image only when the presence changes.

## Menu bar icon

The item works like the system's Sound and Bluetooth extras: the first click
opens the panel and the item stays highlighted while it is open; a second
click, a click outside or Esc closes it and clears the highlight. Dimmed
states are drawn at half opacity, never as a disabled button, so a click
always opens the panel. `StatusItemLook` holds these rules, with tests.
Mouse clicks on the item are taken by a local event monitor before the
button's own click tracking, which used to reset the highlight on mouse up;
the button's action stays for VoiceOver and the keyboard.

The icon says where the earbuds are, as far as the protocol tells us:

| State | Symbol | How we know | Confidence |
|---|---|---|---|
| Not connected (case closed, out of range, or not connected to this Mac) | `earbuds.case`, dimmed | no audio link to this Mac | confirmed |
| Connected, controls on another device | `earbuds`, dimmed | the earbuds refused the control channel | confirmed |
| Connected, both buds in the case | `earbuds.case.fill` | no bud reports a battery (`ff` in the state entries and in the `01 03` push) | confirmed: `ff` while a bud sits in the case |
| Only the left bud out | `earbud.left` | only the left battery is present | confirmed |
| Only the right bud out | `earbud.right` | only the right battery is present | confirmed |
| Both buds out | `earbuds` | both batteries present | confirmed |

The case lid itself is not observable: the earbuds connect when the lid
opens and drop the link a few seconds after it closes, so "case closed" and
"disconnected" are the same state for us. The `01 02` push (in/out of the
case) is not decoded; the app reads the full state when it arrives, which
updates the batteries and so the icon. The tooltip adds the listening mode.

Only generic SF Symbols are used: Apple's AirPods-shaped symbols may only
depict Apple products.

## Settings

A window in the style of current System Settings panes, with toolbar tabs:

- **General**: Open at Login (asked once on the first run), the version,
  Check for Updates, and Install Updates Automatically (off by default; on
  start and panel open, at most every six hours).
- **Earbuds**: the model and firmware; the microphone behaviour below;
  Resume Playback when a bud goes into the case
  ([resume-from-case.md](resume-from-case.md)); the Accessibility permission
  both media behaviours need; untested controls for unverified models.
- **About**: version, licence, source code, and the non-affiliation note.

Each pane is a grouped form whose rows carry a white SF Symbol on a coloured
rounded square, the title in 13 pt and the explanation under it in 11 pt,
the menu panel's type scale.

| General | Earbuds | About |
|---|---|---|
| ![](screenshots/settings-general-light.png) | ![](screenshots/settings-earbuds-light.png) | ![](screenshots/settings-about-light.png) |
| ![](screenshots/settings-general-dark.png) | ![](screenshots/settings-earbuds-dark.png) | ![](screenshots/settings-about-dark.png) |

## When the microphone is in use

On by default, two switches in Settings:

- **Switch to Transparency.** When a call, dictation or a recording uses the
  microphone while the earbuds are the Mac's output or input, the earbuds
  switch to Transparency; when it ends they go back to the previous mode,
  unless the mode was changed meanwhile (from the menu or on the earbuds).
- **Pause media.** If some other app is playing audio without recording (so,
  not the call itself), OpenBuds presses the play/pause media key, and
  presses it again afterwards only if it was what paused the media and the
  media is still stopped.

Detection reads CoreAudio's process list (macOS 14.2+:
`kAudioProcessPropertyIsRunningInput` / `IsRunningOutput`) through CoreAudio
property listeners, so nothing runs while nothing changes, and needs no
microphone permission; it never reads audio. A change must last 3 s
before switching and 5 s before restoring, so short route changes do not
flip the mode. Before macOS 14.2 it falls back to the default input device
running, and media is not paused.

Limits:

- Any app recording while the earbuds are in use counts, not only calls.
- A call on the Mac's built-in microphone with the earbuds as output counts;
  a call entirely on other devices does not.
- Pressing the media key needs the Accessibility permission; without it
  OpenBuds does not pause anything, and Settings offers to allow it. The key
  goes to whichever app owns Now Playing, which is usually, not always, the
  one playing.
- A browser playing a video and running a call in the same process looks like
  the call: it is not paused.

Pausing when an earbud leaves the ear stays with the earbuds' own setting.

## App icon

![](icon/openbuds-icon.png)

Two abstract earbuds leaning apart, white glass on a teal-to-indigo gradient.
The source is an Icon Composer document (`macos/Resources/AppIcon.icon`, the
glyph is [icon/glyph.svg](icon/glyph.svg)); `scripts/build-app.sh` compiles it
with `actool` into `Assets.car` (Liquid Glass, light, dark and tinted on
macOS 26+) and `AppIcon.icns`. Where `actool` cannot compile `.icon` files
(the CI runners, a macOS 15 host), the build uses the committed
`macos/Resources/AppIcon.car` and `AppIcon.icns`, compiled from the same
document on a newer Mac; recompile them after editing the icon.
The Android launcher icon should use the same glyph and gradient.
