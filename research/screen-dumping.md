





## Why it's not accessible cross-process

`intrinsicWidth`/`intrinsicHeight` are properties of the `Drawable` object in memory, loaded from the app's private resource table (`resources.arsc`). There's no IPC or accessibility API that exposes them to other processes.

## Workaround: decompile the APK

Since you have adb, you can pull the APK and inspect the drawables directly:

```bash
# Find the APK path
adb shell pm path com.example.app
# → package:/data/app/.../base.apk

# Pull it
adb pull /data/app/.../base.apk ./target.apk

# Decompile resources
# (install apktool or jadx on Kali)
apktool d target.apk -o decompiled/
# or for a quick look at drawables:
jadx -d jadx_out/ target.apk
```

Then look in `decompiled/res/drawable*/` (or `drawable-*dpi/`) for the actual asset:

- **Vector drawables** (`res/drawable/ic_*.xml`): the `android:width` / `android:height` attributes are the intrinsic size.
- **Bitmaps** (`res/drawable-xxhdpi/foo.png`): the pixel dimensions of the file divided by the density bucket (`xxhdpi` = 3×) gives you the dp size.
- **9-patches** (`.9.png`): same as bitmaps, minus the 1px border.

You can also grep the compiled resource table without full decompilation:

```bash
# Quick: list all drawable resource names + their declared sizes (vectors)
unzip -p target.apk res/drawable/*.xml | grep -o 'android:width="[^"]*"'
```

## Summary

| Approach | What you get |
|---|---|
| `uiautomator dump` / AccessibilityService | Rendered bounds only (what's on screen) |
| Decompile APK | **Intrinsic** size as defined in the resource (what the dev intended) |

The rendered size (from bounds) and the intrinsic size can differ — e.g., a 24dp vector scaled to 48dp via `layout_width`. Decompiling gives you the source-of-truth value.





Given your constraints (no source code, adb, Kali laptop), here's what's actually accessible:

## 1. `uiautomator dump` — your primary tool

```bash
adb shell uiautomator dump /sdcard/ui.xml
adb pull /sdcard/ui.xml
```

Every element gives you:

- **`bounds="[x1,y1][x2,y2]"`** → rendered width/height in px (e.g. `[120,340][200,420]` = 80×80 px)
- **`class`** → tells you if it's an `ImageView`, `TextView`, `Button`, etc.
- **`content-desc`** → often the icon's label
- **`text`** → the actual string

From bounds you get **rendered** icon size and text view size. You can convert px → dp:

```bash
# Get device density
adb shell wm density
# e.g. 420dpi → 1dp = 420/160 = 2.625px
```

**Limitation:** No font size, no intrinsic drawable size, no color.

## 2. Font size — requires a sideloaded AccessibilityService

This is the only cross-process way to get `textSizeInPx` (API 30+). You'd need to build and sideload a minimal app with an `AccessibilityService`:

```kotlin
// In onAccessibilityEvent:
val node = event.source ?: return
node.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_RENDERING_INFO_KEY, null)
val info = node.extraRenderingInfo ?: return
val textSizePx = info.textSizeInPx   // e.g. 21.0f
val layoutSize = info.layoutSize     // Size(width, height) in px
```

You can write this as a tiny app (even just a service that logs to logcat), sideload it via `adb install`, and trigger it. On Kali you'd just `adb logcat` to read the output.

**Caveats:**
- Only works on **API 30+** devices
- Only returns data for `TextView` nodes (not images)
- The target app must not have `FLAG_SECURE` (banking apps often do)

## 3. Practical workflow on Kali

```bash
# 1. Dump the hierarchy
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml

# 2. Parse with a quick Python script to extract sizes
python3 -c "
import xml.etree.ElementTree as ET, re
tree = ET.parse('ui.xml')
for node in tree.iter('node'):
    cls = node.get('class','')
    bounds = node.get('bounds','')
    text = node.get('text','')
    desc = node.get('content-desc','')
    m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', bounds)
    if m:
        w, h = int(m.group(3))-int(m.group(1)), int(m.group(4))-int(m.group(2))
        if w > 0 and h > 0:
            print(f'{cls:40s} {w}x{h}px  text={text!r}  desc={desc!r}')
"

# 3. Get density for dp conversion
adb shell wm density
```



# Screen Dumping:

```bash
┌──(fury㉿kali)-[~/termux/screen-reader/research]
└─$ adb shell uiautomator dump /storage/emulated/0/Download/remote-kali/notification.xml
UI hierchary dumped to: /storage/emulated/0/Download/remote-kali/notification.xml
                                                                                                                                                                                                
┌──(fury㉿kali)-[~/termux/screen-reader/research]
└─$ adb pull /storage/emulated/0/Download/remote-kali/notification.xml                  
/storage/emulated/0/Download/remote-kali/notification.xml: 1 file pulled, 0 skipped. 9.7 MB/s (46196 bytes in 0.005s)
                                                                                                                                                                                                
┌──(fury㉿kali)-[~/termux/screen-reader/research]
└─$ ls
My-one-app.xml  notification.xml
                                                                                                                                                                                                
┌──(fury㉿kali)-[~/termux/screen-reader/research]
└─$ adb shell wm size      # e.g. 1080x2340
adb shell wm density
Physical size: 720x1612
Physical density: 320
```


```bash
┌──(fury㉿kali)-[~/termux/screen-reader/research]
└─$ npm install -g appium
appium driver install uiautomator2
appium plugin install --source=npm appium-inspector-plugin

added 195 packages in 47s
✔ Checking if 'appium-uiautomator2-driver' is compatible
✔ Installing 'uiautomator2'
✔ Validating 'uiautomator2'
ℹ Driver uiautomator2@10.8.8 successfully installed
- automationName: UiAutomator2
- platformNames: ["Android"]
✔ Checking if 'appium-inspector-plugin' is compatible
✔ Installing 'appium-inspector-plugin'
✔ Validating 'appium-inspector-plugin'
ℹ Plugin inspector@2026.12.1 successfully installed
                                                                                                                                                                                                
┌──(fury㉿kali)-[~/termux/screen-reader/research]
└─$ appium --use-plugins=inspector --allow-cors

[ERROR] Unrecognized arguments: --allow-cors
                                                                                                                                                                                                
┌──(fury㉿kali)-[~/termux/screen-reader/research]
└─$ appium --use-plugins=inspector             
[Appium] Attempting to load plugin inspector...
[Appium] Welcome to Appium v4.1.0
[Appium] Non-default server args:
[Appium] {
  usePlugins: [
    'inspector'
  ]
}
[Appium] Attempting to load driver uiautomator2...
[HTTP] Appium REST http interface listener started on http://0.0.0.0:4723
[HTTP] You can provide the following URLs in your client code to connect to this server:
    http://127.0.0.1:4723/ (only accessible from the same host)
    http://192.168.0.101:4723/
[Appium] Available drivers:
[Appium]   - uiautomator2@10.8.8 (automationName 'UiAutomator2')
[Appium] Available plugins:
[Appium]   - inspector@2026.12.1 (ACTIVE)
[HTTP] --> GET / 
[HTTP] <-- GET / 404 30 ms - 1468
[HTTP] --> GET /favicon.ico 
[HTTP] <-- GET /favicon.ico 404 4 ms - 1451
[HTTP] --> GET / 
[HTTP] <-- GET / 404 3 ms - 1468
[HTTP] --> GET /favicon.ico 
[HTTP] <-- GET /favicon.ico 404 2 ms - 1451
^C[Appium] Received SIGINT - shutting down
[HTTP] Closing Appium HTTP server
[HTTP] Appium HTTP server has been successfully closed after 1ms
                                                                                                                                                                                                
┌──(fury㉿kali)-[~/termux/screen-reader/research]
└─$ appium --use-plugins=inspector --allow-insecure='*:cors'   
[Appium] Attempting to load plugin inspector...
[Appium] Welcome to Appium v4.1.0
[Appium] Non-default server args:
[Appium] {
  allowInsecure: [
    '*:cors'
  ],
  usePlugins: [
    'inspector'
  ]
}
[Appium] Explicitly enabling insecure features:
[Appium]     *:cors
[Appium] Attempting to load driver uiautomator2...
[HTTP] Appium REST http interface listener started on http://0.0.0.0:4723
[HTTP] You can provide the following URLs in your client code to connect to this server:
    http://127.0.0.1:4723/ (only accessible from the same host)
    http://192.168.0.101:4723/
[Appium] You have enabled CORS requests from any host. Be careful not to visit sites which could maliciously try to start Appium sessions on your machine
[Appium] Available drivers:
[Appium]   - uiautomator2@10.8.8 (automationName 'UiAutomator2')
[Appium] Available plugins:
[Appium]   - inspector@2026.12.1 (ACTIVE)
[HTTP] --> GET /inspector 
[HTTP] <-- GET /inspector 200 25 ms - 698
[HTTP] --> GET /inspector/assets/index-DYldUUVW.js 
[HTTP] --> GET /inspector/assets/browser-DES5WPaE.js 
[HTTP] --> GET /inspector/assets/index-DWCh5l09.css 
[HTTP] --> GET /inspector/assets/__vite-browser-external-C-JUvSDO.js 
[HTTP] <-- GET /inspector/assets/browser-DES5WPaE.js 200 25 ms - 610
[HTTP] --> GET /inspector/assets/dist-BCVLs5kH.js 
[HTTP] <-- GET /inspector/assets/index-DWCh5l09.css 200 27 ms - 22471
[HTTP] <-- GET /inspector/assets/__vite-browser-external-C-JUvSDO.js 200 22 ms - 2038
[HTTP] <-- GET /inspector/assets/dist-BCVLs5kH.js 200 14 ms - 19149
[HTTP] <-- GET /inspector/assets/index-DYldUUVW.js 200 41 ms - 5500978
[HTTP] --> GET /inspector/locales/en/translation.json 
[HTTP] <-- GET /inspector/locales/en/translation.json 200 1 ms - 18646
[HTTP] --> GET /inspector/assets/prism-dark-LZPtkJrS.css 
[HTTP] <-- GET /inspector/assets/prism-dark-LZPtkJrS.css 200 2 ms - 4319
[HTTP] --> GET /inspector/favicon.svg 
[HTTP] <-- GET /inspector/favicon.svg 200 2 ms - 2559
[HTTP] --> GET /inspector/assets/sauce_logo_dark-DjT_TW-t.svg 
[HTTP] <-- GET /inspector/assets/sauce_logo_dark-DjT_TW-t.svg 200 3 ms - 5829
[HTTP] --> GET /inspector/assets/browserstack_logo_dark-DWx6Ye7N.svg 
[HTTP] <-- GET /inspector/assets/browserstack_logo_dark-DWx6Ye7N.svg 200 2 ms - 5770
[HTTP] --> GET /inspector/assets/testmuai_logo_dark-dOxJwvKU.svg 
[HTTP] <-- GET /inspector/assets/testmuai_logo_dark-dOxJwvKU.svg 200 3 ms - 24601
[HTTP] --> GET /inspector/assets/testingbot_logo_dark-CTaAQQj6.svg 
[HTTP] <-- GET /inspector/assets/testingbot_logo_dark-CTaAQQj6.svg 200 3 ms - 24818
[HTTP] --> GET /inspector/assets/experitest_logo-BAyRRFrC.svg 
[HTTP] --> GET /inspector/assets/robotqa_logo_dark-CKoAtdAt.svg 
[HTTP] --> GET /inspector/assets/remotetestkit_logo-xtC_-iFH.svg 
[HTTP] --> GET /inspector/assets/bitbar_logo-BUfvFylt.svg 
[HTTP] --> GET /inspector/assets/perfecto_logo-CUdebKf8.svg 
[HTTP] <-- GET /inspector/assets/experitest_logo-BAyRRFrC.svg 200 12 ms - 6329
[HTTP] --> GET /inspector/assets/kobiton_logo_dark-BEW4qjP0.svg 
[HTTP] <-- GET /insp
```

