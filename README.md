# Screen Text Copier

A small Android app that copies text exposed by the active screen's accessibility tree. It uses Android's accessibility nodes, not screenshots or OCR, and has no text-to-speech feature.

## Use it

1. Install the debug APK and open Screen Text Copier.
2. Open Accessibility settings from the app and enable the Screen Text Copier service.
3. Add the **Copy screen** Quick Settings tile. Android 13 and newer can show the add-tile prompt from the app; on older versions, add it from Quick Settings edit mode.
4. Open the app or screen whose text you want to copy, then tap **Copy screen** in Quick Settings.

On Android 8.0 and newer with a software navigation button available, you can also invoke the service using the system **Accessibility button**. The Accessibility button and Quick Settings tile show a confirmation toast with the number of copied items or the reason copying failed. The in-app button shows the status in the app.

The app also has a button to copy its current screen and an optional **Debug node bounds** overlay. The overlay draws outlines and labels for nodes the service can inspect.

For Better App confirmation screens, the service recognizes the package, confirmation heading, screen title, static row labels, and supplied view IDs from the research dumps. It uses each static label to find the dynamic value in the same row, without using the value text as a selector. Priorities are: mobile money — **Send to**, **Amount**, **Transaction cost**; Buy Goods — **Pay to**, **Amount**, **Transaction cost**; Pochi — **Send to**, **Amount**, **Transaction cost**; Paybill — **Account name**, **Account number**, **Amount**, **Transaction cost**. Only the text after each requested label is copied, joined with newlines into one clipboard item. Unrecognized screens are logged for selector debugging but are not copied.

## Permissions and data

The only special access is the user-enabled AccessibilityService. Android requires that approval in system settings. The service copies a screen only after the in-app button, Quick Settings tile, or system Accessibility button is pressed. When the debug overlay is enabled, it refreshes node outlines after accessibility changes, but it does not copy automatically. Requested text is written to the system clipboard when the service is triggered and is marked sensitive in the clipboard description on Android 13 and newer. Debuggable builds also write accessible node text and the selected clipboard text to Logcat.

The service walks every visible node in the active accessibility subtree in depth-first order and collects its text, content description, state description, and editable-field hint where available. Apps that do not expose useful accessibility nodes, including some custom-rendered screens, will provide little or no text.

For debugging, filter Logcat with `ScreenTextCopier`, for example `adb logcat -s ScreenTextCopier:V`. Debuggable builds log each nonempty accessible node's package, class, resource ID, and actual text, plus the final selected clipboard text, trigger, strategy, counts, and copy result. Text values are excluded from logs in non-debuggable builds.

## Project and build workflow

- Kotlin and Jetpack Compose, package/application ID `com.fury.screenreader`.
- Minimum API 24 for Quick Settings tiles; compile and target API 37 to match the supplied Colab toolchain.
- Source and app configuration live here. The Android SDK, generated Gradle Wrapper, build output, and APK belong to the Colab runtime.
- Use `/home/fury/COLAB/remote-Android/colab/MasterBuild.ipynb` to build and download `app-debug.apk` after this source is committed and pushed to its app repository.

This project has no runtime network or storage dependency. No local Android build is included in this workflow.
