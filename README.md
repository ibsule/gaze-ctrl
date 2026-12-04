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

[Phone testing guide](docs/phone-testing.md)
