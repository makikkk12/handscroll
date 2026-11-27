# HandScroll

Scroll TikTok on Android with hand gestures. No touching the screen.

| Gesture | What happens |
|---|---|
| ✋ Move your hand **up** | Next video |
| ✋ Move your hand **down** | Previous video |
| ✊ Make a **fist** (hold ½ second) | Pause / play |

It uses the front camera and Google's MediaPipe hand tracking, all on the phone. Nothing is uploaded anywhere.

---

## 1. Build the APK (pick one)

### Option A: Android Studio on a PC (easiest)

1. Install **Android Studio** (free): https://developer.android.com/studio
2. Unzip this folder, then in Android Studio choose **File → Open** and pick the `handscroll` folder.
3. Wait for "Gradle sync" to finish. The first time it downloads the tools and the hand model, so you need internet.
4. Plug in your phone with USB debugging on and press the green ▶ **Run** button. The app installs straight to your phone.
   - Or use **Build → Build App Bundle(s) / APK(s) → Build APK(s)**, then copy `app/build/outputs/apk/debug/app-debug.apk` to your phone.

### Option B: No PC, build on GitHub (works from your phone)

1. Create a free GitHub account and a new repository.
2. Upload all the files in this folder, including the hidden `.github` folder.
3. Open the **Actions** tab. The **Build APK** job runs automatically (about 5–8 minutes).
4. When it shows a green check, open the run and download **HandScroll-apk** under *Artifacts*. Unzip it to get `app-debug.apk`.

## 2. Install and set up on the phone

1. Open the APK and allow "Install unknown apps" if Android asks.
2. Open **HandScroll** and do the 3 setup steps:
   - **Camera → Allow**
   - **Accessibility → Turn on**, then find *HandScroll* in the list and switch it on.
     - If it's greyed out or says **"Restricted setting"** (Android 13+ does this for apps not from the Play Store):
       go back to HandScroll, tap **Open App info**, tap **⋮** in the top-right, choose **Allow restricted settings**, then try again.
   - **Notifications → Allow** (gives you a Stop button in the notification bar)
3. Tap **Start**, then open TikTok.

## 3. Tips for it to work well

- Prop the phone up (stand, cup, pillow) so the front camera can see your hand.
- Keep your hand **30–60 cm** away, palm facing the phone.
- Use good light. Very dark rooms make tracking miss.
- Make one quick, clear move, then let your hand come back slowly.
- Swipes too easily? Lower **Sensitivity**. Hand needs to move too much? Raise it.
- It only acts inside TikTok unless you turn on *"Also work in Reels, Shorts and other apps"*.
- It ignores the camera while the screen is off, but stop it when you're done to save battery.

## Troubleshooting

| Problem | Fix |
|---|---|
| "App blocked to protect your device" when installing | Play Store → profile → Play Protect → ⚙ → turn off **Scan apps with Play Protect**, install, then turn it back on. |
| HandScroll is grey in Accessibility ("Controlled by restricted setting") | App info → ⋮ → **Allow restricted settings**, then switch it on. |
| Misses your hand | Watch the dot at the left edge: grey = no hand seen, green = hand seen, purple flash = gesture done. If it stays grey, add light or move your hand closer/further. |
| Nothing happens | Check that the notification says "Watching for your hand…". Make sure Accessibility is still on; some phones switch it off to save battery. |
| Phone switches it off after a while | Settings → Apps → HandScroll → Battery → **Unrestricted** (Xiaomi/Oppo/Vivo/Realme: also allow **Autostart**). |
| Updating | Builds from 1.1 on are signed with the same key (`app/handscroll-debug.jks`), so a new APK installs over the old one. Going from 1.0 to 1.1 needs one uninstall first. |
| "Hand model is missing" | The first build didn't download the model. Build again with internet on, or download it yourself from the link in `app/build.gradle.kts` and save it as `app/src/main/assets/hand_landmarker.task`. |
| Swipes the wrong way | Make sure the phone is upright (portrait). |

## How it works (for developers)

- `GestureService.kt`: background service. Reads the front camera with CameraX and runs MediaPipe Hand Landmarker.
- `HandGestureDetector.kt`: watches the palm's position. A fast vertical move becomes a swipe; a held fist becomes pause. Cooldowns stop the "hand coming back" motion from triggering the opposite swipe.
- `ScrollAccessibilityService.kt`: performs the swipe/tap on screen with `dispatchGesture` (the only way Android lets an app touch another app).
- `MainActivity.kt`: setup screen and settings.

Tweak timings at the bottom of `HandGestureDetector.kt`.
