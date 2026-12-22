# 8. Local setup

How to build the app and run it on your computer.

## Requirements

- [Android Studio](https://developer.android.com/studio) with the Android SDK. Gradle downloads the SDK platform it needs.
- JDK 25. The one included in Android Studio works; to use it from a terminal on macOS:

  ```bash
  export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
  ```

- An Android phone (8.0 or later) or an emulator **with Google Play**, which Google sign-in needs. Create it in Android Studio, in Device Manager.
- The commands below use `adb`, in the SDK's `platform-tools` folder.

## Get the code and build it

```bash
git clone https://github.com/paulaciano/organizada.git
cd organizada
./gradlew lint testDebugUnitTest assembleDebug
```

If Gradle does not find the Android SDK, open the project once in Android Studio, or set `ANDROID_HOME` to the SDK folder (`~/Library/Android/sdk` on macOS).

This builds **Organizada Dev**, the development variant. It is installed next to the real app and uses its own folder and spreadsheet, so it never touches real data.

## Register your build with Google

Google only lets an app sign in if its package name and signing certificate are registered. Each computer signs development builds with its own key, so each one has to be registered. Without this the app builds and opens, but sign-in fails. No key or secret goes into the code.

1. Create a project in the [Google Cloud console](https://console.cloud.google.com).
2. Enable the [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) and the [Google Sheets API](https://console.cloud.google.com/apis/library/sheets.googleapis.com).
3. In [Google Auth Platform](https://console.cloud.google.com/auth/overview), complete the initial form with audience **External**.
4. In **Data Access**, add the scope `https://www.googleapis.com/auth/drive.file`.
5. In **Audience**, add the Google accounts that will sign in as test users.
6. Get the SHA-1 fingerprint of your development key, in the `debug` variant of:

   ```bash
   ./gradlew :app:signingReport
   ```

7. In **Clients**, create a client of type **Android** with package name `com.ladelpueblo.organizada.dev` and that SHA-1.

While the Google project is in "Testing", access expires after 7 days and the app asks for it again.

## Run the app

From Android Studio, choose a device and press Run. From a terminal, with the device already running:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open **Organizada Dev** and tap "Entrar con Google".

## Problems

- **The emulator hangs while starting on an Intel Mac** (Android 37 image): start it from a terminal with memory protection keys (PKU) off, replacing `<name>` with one from `emulator -list-avds`. `emulator` is in the SDK's `emulator` folder.

  ```bash
  emulator -avd <name> -qemu -append nopku
  ```

- **`@` or other symbols cannot be typed in the emulator:** turn on its on-screen keyboard.

  ```bash
  adb shell settings put secure show_ime_with_hard_keyboard 1
  ```
