# Gaze Control for Android

Gaze Control is an Android app that lets you move a cursor on your mobile device with your eyes and wink to select what it’s pointing at. It uses the phone’s selfie camera and processes the video on the device.

## Architecture

CameraX supplies the camera frames, MediaPipe Face Landmarker tracks the eyes and face, and the app maps that data to screen coordinates. Jetpack Compose handles the first in-app controls. An Android Accessibility Service is planned for sending gestures to other apps.

![Architecture diagram showing the camera, face tracking, gaze cursor, gesture recognition, and the in-app and cross-app control paths](docs/gaze-ctrl-v1.png)

