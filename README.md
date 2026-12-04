# Gaze Control for Android

Gaze Control is an Android app that lets you move a cursor on your mobile device with your eyes and wink to select what it’s pointing at. It uses the phone’s selfie camera and processes the video on the device.

## Architecture

CameraX supplies the camera frames, MediaPipe Face Landmarker tracks the eyes and face, and the app maps that data to screen coordinates. Jetpack Compose handles the first in-app controls. An Android Accessibility Service is planned for sending gestures to other apps.

![Architecture diagram showing the camera, face tracking, gaze cursor, gesture recognition, and the in-app and cross-app control paths](docs/gaze-ctrl-v1.png)

## Run the prototype

Open this folder in Android Studio with JDK 17 or later and Android SDK Platform 36 installed. Let Gradle sync, connect an Android phone with USB debugging enabled, approve the debugging prompt on the phone, then select the phone and run the `app` configuration.

To build the debug APK from the terminal, set `ANDROID_HOME` to your Android SDK directory or let Android Studio create `local.properties`, then run:

```sh
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. With a phone connected and `adb` from Android SDK Platform-Tools on your path, run `adb install -r app/build/outputs/apk/debug/app-debug.apk` and open **Gaze Control** on the phone. The prototype supports Android 9 and later.

## Check live tracking on a phone

1. Hold the phone in portrait, tap **Start tracking**, and allow camera access. When the app finds your face, it shows both blink scores, iris positions, and head pose.
2. Wink with your left eye, then your right. Watch for the score on the corresponding side to rise. The labels refer to your own left and right.
3. Turn away or cover the front camera. The readout should clear until your face returns.
4. Tap **Stop tracking** and check that the camera indicator goes away. Start again, go Home, and reopen the app. Tracking should stay off until you start it again.

The prototype bundles Google's [MediaPipe Face Landmarker model](https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task) (float16, version 1). Frames are processed on the phone and discarded after analysis. The app has no internet permission.

## Calibrate and check the gaze cursor

1. Start tracking and open **Gaze workspace**. Hold the phone as you normally would, then tap **Calibrate**. Look at each dot until it moves to the next point. The app saves the fitted calibration on the phone.
2. Look at several numbered targets, including adjacent ones. A target highlights when the cursor has a clear choice. Look away or cover the camera to check that the highlight clears, then look back to resume.
3. Tap **Check accuracy** and follow the outlined targets. The results show the distance from the raw gaze estimate to each target center in dp, and which target was highlighted during the sample window.
4. If you change how you hold the phone and the cursor starts to drift, tap **Calibrate** again.

## Select a target and run the handheld pilot

Aim at a numbered target until it highlights, then close and reopen your **left eye**. A check mark shows the target the app selected. In **Options**, choose **Gaze hold** to select by keeping your eyes on a highlighted target until the bar fills. Look away to cancel a hold.

Run the pilot separately for each mode you want to compare:

1. In **Options**, select **Left wink** or **Gaze hold**, then choose **Run handheld pilot**. Each of the 20 prompts gives you ten seconds to select the outlined target.
2. After the last prompt, tap **Start reading**. Read normally for two minutes with the phone in your usual grip. There is no need to select the buttons below the text.
3. Answer the comfort question and note the results. Compare correct first tries, wrong targets, and timeouts. A timeout where the intended target highlighted helps identify a possible confirmation problem.

The pilot stores trial events, the comfort answer, and the device and target layout in the app’s private storage. It keeps the latest run for each confirmation mode and reading-control layout.

## Try swipes, zoom, and long press

Open **Gaze workspace → Options → Practice swipes and zoom**. Look at a swipe or zoom control, then select it with your current confirmation mode. Swiping left reveals the tiles to the right, and swiping up reveals the tiles below. Zoom changes one step at a time.

In **Left wink** mode, aim at the center tile and wink with your **right eye** to open its long-press menu. Right-winking a control opens its settings. Use **Options → Customize action controls** to rearrange or disable controls, turn off right-wink long press, or assign **Tile options** to a button for gaze-hold use.

## Compare Android phones

Run the handheld pilot on the S24 Ultra, a midrange phone, and a budget phone. Repeat in typical indoor light and dim light, with glasses where applicable. Hold the phone as you normally would. Run **Run pilot with action controls** to repeat the reading test with the swipe and zoom controls visible, including right-wink confirmation when enabled.

Keep each run’s summary with the lighting, glasses, and grip notes. The app reports the device, smallest target dimensions, closest horizontal gap, tracking interruptions, and average response time alongside the selection results. Use the intended highlight information to distinguish aiming errors from missed confirmations before adjusting the tracker.
