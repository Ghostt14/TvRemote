# OpenRemote

Universal TV remote for Android. One app, any TV on your Wi-Fi, **nothing to install on the TV**, and no pairing code every time you open it.

> **Status: v0.1 prototype.** The full UI works, TV discovery works, Stable connection and instant control are in the works


## Goals and how we get there

| Goal                            | How                                                                                                                                                                                |
| ------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Works with every TV brand       | One `TvDriver` interface, one driver per protocol family.                                                                                                                          |
| Nothing installed on the TV     | Only protocols the TV already speaks (Roku ECP, Android TV Remote v2, Samsung/LG WebSockets, Fire TV).                                                                             |
| Pair once, never again          | Pairing tokens/certificates are stored per TV on the phone and reused silently on every launch.                                                                                    |
| Instant, no-lag input           | One persistent connection per TV, kept alive and auto-reconnected. Keys go through an ordered background queue, never blocking the UI. Hold-to-repeat on arrows and volume.        |
| Finds your TV by itself         | Broadcast discovery (SSDP) for names and models, plus a scan for each brand's control port. Nothing to save: the finder always shows what's on the network now. Or add a TV by IP. |
| Trackpad and Wii-style pointing | Trackpad swipes become arrow keys.<br>Gyro mode: hold the pad and tilt the phone.                                                                                                  |
| Voice assistant button          | Sends the TV's assistant key (Google Assistant, Bixby, Alexa where the TV allows it).<br>Voice-to-text: use your phone keyboard's mic                                              |
| Know what's on each HDMI port   | Long-press an input, name it and pick an icon (PlayStation, Xbox, Switch… from the Simple Icons library). Auto-detect later where the TV reports it.                               |
|                                 |                                                                                                                                                                                    |


## What works today

| Area                                                                                                                            | State                                                                                                                                                          |
| ------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| UI (top bar, D-pad / trackpad / gyro, VOL⇄CH sliding panel, real installed apps, pinnable app and input rows, keyboard, media keys, TV info, settings) | Working                                                                                                                                                        |
| Network discovery, remembers last TV, auto-reconnect                                                                            | Working                                                                                                                                                        |
| Roku                                                                                                                            | Full control, no pairing, real app list with icons                                                                                                             |
| Fire TV                                                                                                                         | Pair once with the 4-digit code (Amazon's local remote service). Use Fire's own fast commands on TVs with Fire TV built in; sticks fall back to ADB debugging. |
| Android TV / Google TV (Sony, Philips, TCL…)                                                                                    | Pair once with the 6-character code. (this protocol can't list apps). *Untested on hardware.*                                                                  |
| Samsung (Tizen)                                                                                                                 | Tap "Allow" once. *Untested on hardware.*                                                                                                                      |
| LG webOS                                                                                                                        | Experimental (unsigned pairing). *Untested.*                                                                                                                   |
| Vizio                                                                                                                           | Detected only                                                                                                                                                  |

## Project layout

```mermaid
flowchart LR
  subgraph UI["UI, Jetpack Compose (ui/)"]
    MAIN["MainActivity<br/>phone volume buttons"]
    SCREEN["RemoteScreen.kt<br/>top bar · pad · buttons · pinned app and input rows"]
    CTRL["Controls.kt<br/>D-pad · trackpad · gyro · VOL⇄CH panel · volume slider"]
    SHEETS["Sheets.kt<br/>TV finder · more panels · PIN · settings"]
    LOOK["Theme.kt · InputIcons.kt"]
  end
  subgraph Core["App core"]
    VM["RemoteViewModel<br/>connect loop · volume · apps and icons · pins · scan"]
    STORE["TvStore<br/>last TV · pairing tokens · settings · pins"]
    MODEL["Models.kt<br/>Brand · Key · TvApp · app catalog"]
  end
  subgraph Drivers["Drivers (driver/)"]
    FACT["TvDriver + DriverFactory"]
    ROKU["RokuDriver<br/>HTTP ECP"]
    SAM["SamsungDriver<br/>WebSocket"]
    LG["LgDriver<br/>WebSocket SSAP"]
    FIRE["FireTvDriver<br/>HTTPS + PIN, ADB fallback"]
    ATV["AndroidTvDriver<br/>TLS + protobuf + PIN"]
    STUB["StubDriver<br/>Vizio · demo"]
  end
  subgraph Helpers["Network helpers"]
    DISC["Discovery<br/>SSDP + parallel port scan"]
    NET["Net.kt<br/>TLS client · Wake-on-LAN"]
    CERT["CertTool.kt · Protobuf.kt"]
  end
  TV["TV on the same Wi-Fi"]
  MAIN --> VM
  SCREEN --> CTRL
  SCREEN --> SHEETS
  SCREEN --> VM
  SHEETS --> VM
  LOOK --> SCREEN
  VM --> STORE
  VM --> MODEL
  VM --> FACT
  VM --> DISC
  FACT --> ROKU
  FACT --> SAM
  FACT --> LG
  FACT --> FIRE
  FACT --> ATV
  FACT --> STUB
  ATV --> CERT
  SAM --> NET
  LG --> NET
  FIRE --> NET
  ROKU --> TV
  SAM --> TV
  LG --> TV
  FIRE --> TV
  ATV --> TV
  DISC --> TV
```

## License

GPL-3.0. You're free to use, modify and share this, but any version you distribute must stay open source under the same license and keep the original copyright notice.

Copyright (C) 2026 YOUR NAME


Icon credits are in [ICONS.md](ICONS.md).
