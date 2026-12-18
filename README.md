# Screen Reader

A small Android app that reads text exposed by the active screen's accessibility tree. It uses Android's accessibility nodes, not screenshots or OCR.

## Use it

1. Install the debug APK and open Screen Reader.
2. Open Accessibility settings from the app and enable the Screen Reader service.
3. Add the **Read screen** Quick Settings tile. Android 13 and newer can show the add-tile prompt from the app; on older versions, add it from Quick Settings edit mode.
4. Open the app or screen you want read and tap **Read screen** in Quick Settings.

The app also has a button to read its current screen and an optional **Debug node bounds** overlay. The overlay draws outlines and labels for nodes the service can inspect.

## Permissions and data

The only special access is the user-enabled AccessibilityService. Android requires that approval in system settings. In normal mode, the service reads the active window only after a button or tile request. When the debug overlay is enabled, it also refreshes node outlines after accessibility changes, but it does not speak automatically. Screen text is not saved or sent by this app. Speech uses the device's selected text-to-speech engine, whose own behavior depends on the user's settings.

The service walks every visible node in the active accessibility subtree in depth-first order and reads its text, content description, state description, and editable-field hint where available. Apps that do not expose useful accessibility nodes, including some custom-rendered screens, will provide little or no text. Add target-specific adapters after selecting the apps or screens that need them. Selector scripting is not part of this first version.

## Project and build workflow

- Kotlin and Jetpack Compose, package/application ID `com.fury.screenreader`.
- Minimum API 24 for Quick Settings tiles; compile and target API 37 to match the supplied Colab toolchain.
- Source and app configuration live here. The Android SDK, generated Gradle Wrapper, build output, and APK belong to the Colab runtime.
- Use `/home/fury/COLAB/remote-Android/colab/MasterBuild.ipynb` to build and download `app-debug.apk` after this source is committed and pushed to its app repository.

This project has no runtime network or storage dependency. No local Android build is included in this workflow.
