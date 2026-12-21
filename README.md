# OpenRemote

A free, open-source universal TV remote for Android. One app, any TV on your Wi-Fi, **nothing to install on the TV**, and no pairing code every time you open it.

> **Status: v0.1 prototype.** The full UI works, TV discovery works, and **Roku** is fully controllable. Other brands connect (and show as reachable) but their key presses aren't wired up yet.

## Goals and how we get there

| Goal | How |
|---|---|
| Works with every TV brand | One `TvDriver` interface, one driver per protocol family. The UI never knows which brand it's talking to. |
| Nothing installed on the TV | Only protocols the TV already speaks (Roku ECP, Android TV Remote v2, Samsung/LG WebSockets, Fire TV). |
| Pair once, never again | Pairing tokens/certificates are stored per TV on the phone and reused silently on every launch. |
| Instant, no-lag input | One persistent connection per TV, kept alive and auto-reconnected. Keys go through an ordered background queue, never blocking the UI. Hold-to-repeat on arrows and volume. |
| Finds your TV by itself | Broadcast discovery (SSDP) for names and models, plus a scan for each brand's control port. Nothing to save: the finder always shows what's on the network now. Or add a TV by IP. |
| Smooth volume | Up/down arrows, or a slider that fires fast up/down presses (most TVs can't set an exact level). |
| Trackpad and Wii-style pointing | Trackpad swipes become arrow keys. Gyro mode: hold the pad and tilt the phone. Real pointer support comes later for TVs that have one (LG). |
| Know what's on each HDMI port | Long-press an input, name it and pick an icon (PlayStation, Xbox, Switch… from the Simple Icons library). Auto-detect later where the TV reports it. |

## What works today

| Area | State |
|---|---|
| UI (top bar, D-pad / trackpad / gyro, VOL⇄CH sliding panel, real installed apps, inputs, keyboard, channels, TV info, settings) | Working |
| Network discovery, remembers last TV, auto-reconnect | Working |
| Roku | Full control, no pairing, real app list with icons |
| Fire TV | Pair once with the 4-digit code (Amazon's local remote service). Keys, real apps with icons, typing. Volume, mute and channels use Fire's own fast commands on TVs with Fire TV built in; sticks fall back to ADB debugging. *Untested on hardware.* |
| Android TV / Google TV (Sony, Philips, TCL…) | Pair once with the 6-character code. Keys, volume, launching well-known apps (this protocol can't list apps). *Untested on hardware.* |
| Samsung (Tizen) | Tap "Allow" once. Keys, real app list, typing. *Untested on hardware.* |
| LG webOS | Experimental (unsigned pairing). *Untested.* |
| Vizio | Detected only |
| Power on | Wake-on-LAN once the TV's MAC is known |
| Voice assistant button | Sends the TV's assistant key (Google Assistant, Bixby, Alexa where the TV allows it). Voice-to-text: use your phone keyboard's mic |

## Get the APK

1. Push this repo to GitHub.
2. Open the **Actions** tab, select the latest **Build APK** run.
3. Download the **OpenRemote-apk** artifact, unzip it, and install the `.apk` on your phone.

You can also run it by hand with **Actions → Build APK → Run workflow**.

## Project layout

```
app/src/main/java/com/openremote/app/
  model/    brands, keys, settings, app catalog
  driver/   TvDriver interface, RokuDriver, StubDriver, network discovery
  data/     saved TVs + settings
  ui/       Compose screens and controls
```

To add a brand: implement `TvDriver`, then return it from `DriverFactory`.

## License

GPL-3.0. You're free to use, modify and share this, but any version you distribute must stay open source under the same license and keep the original copyright notice.

Copyright (C) 2026 YOUR NAME


Icon credits are in [ICONS.md](ICONS.md).
