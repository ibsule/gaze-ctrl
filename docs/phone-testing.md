# Phone testing guide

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

## Try swipes in another app

1. Start tracking and run **Calibrate** again in portrait. This saves where the calibration board sits on your screen, which the cross-app cursor needs.
2. Return to the first screen. Under **Cross-app gaze**, open Android’s accessibility settings and enable **Cross-app gaze**. Return to Gaze Control and tap **Start cross-app gaze**.
3. Open a scrollable page in another app, such as a browser. Look at the page until the cursor appears. Tap **Swipe…**, choose **↑**, then look steadily at the page and close and reopen your left eye within ten seconds. The page should scroll down once. Choose **↓** to swipe down toward earlier content. The arm resets after each swipe.
4. For **←** and **→**, use a carousel or another view that supports horizontal swipes. The arrows describe the direction a finger would move.
5. Arm again, then switch apps or look away until tracking is lost. Check that the arm clears. Tap **Pause** in the overlay, or use the notification action if notifications are enabled. The overlay should disappear and the camera should stop.

If the page does not move, check the message under the floating buttons:

- **Waiting for a clear view of your eyes** means the camera has yet to find a usable gaze position. Check for a visible purple dot while looking at the page.
- **No left wink detected** means the arm expired before Gaze Control confirmed a wink. Arm again, keep both eyes open briefly, and then close and reopen just your left eye.
- **Lost gaze tracking** or **Window changed** means the arm cleared before the swipe. Return to the page and arm again when the button is available.
- **Swipe sent** means Android completed the gesture. Test midway down a long page so there is room to scroll. **Android canceled the gesture** or **Android did not accept the gesture** means the gesture failed after the wink was confirmed.

This first cross-app test uses portrait mode on the phone’s main display. The accessibility service reads window-change events and dispatches the armed swipe. It does not read the contents of other apps.

## Tap a button in another app

1. Start cross-app gaze and open an app with two nearby, harmless targets, such as two links on a browser page.
2. Tap **Arm tap** in the floating controls. Look at your intended target until the purple cursor is over it, then wink with your left eye. Gaze Control sends one tap at the cursor position held just before the wink.
3. Check which target opened. Repeat on the adjacent target while holding the phone in your normal grip. Record where the cursor landed and which target opened.
4. Arm a tap and switch apps before winking to check that it cancels. When finished, tap **Pause**.

## Long-press a target in another app

1. Start cross-app gaze and open a page in Brave with a link that opens a context menu when you hold it with your finger. Put the link below the floating controls.
2. Tap **Arm hold**, look at the link until the purple cursor is over it, then wink with your left eye. Keep your right eye open. You can reopen your left eye normally after the wink because Gaze Control supplies the hold.
3. Check whether the link menu opens once. If the overlay says **Long press sent** and no menu opens, check where the dot landed and whether that target responds to a finger hold.
