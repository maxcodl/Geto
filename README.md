<div align = "center">

<img width="100" src="app/src/main/ic_launcher-playstore.png" alt="Geto" align="center">

# Geto

Apply device settings to your apps

![GitHub Release](https://img.shields.io/github/v/release/JackEblan/Geto?style=for-the-badge)
![GitHub License](https://img.shields.io/github/license/JackEblan/Geto?style=for-the-badge)
![F-Droid Version](https://img.shields.io/f-droid/v/com.android.geto?style=for-the-badge)
![GitHub Downloads (all assets, all releases)](https://img.shields.io/github/downloads/JackEblan/Geto/total?style=for-the-badge)

[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt="Get it on F-Droid" height="80">](https://f-droid.org/en/packages/com.android.geto/)

</div>

About The Project
==================

The only reason I created this app is to turn off that damn Developer Options when using a banking
app. The only annoying thing about it is you have to go to the Settings app. When you turn off that
switch button, your Developer Options configurations will be reset to default. The good thing is
that when you modify your settings through its Shared Preferences, you won't lose all your settings
once the Developer Options is modified. So basically, you have to grant this app
with `android.permission.WRITE_SECURE_SETTINGS` in order for it to modify your Settings values.

> [!IMPORTANT]  
> Watch the tutorial on [YouTube](https://youtu.be/CJrJyHpVVRM?si=ACrEC0hcPed53RAj)

# Setup

## 1. Grant the permission (one time)

Geto cannot change system settings until you grant it `WRITE_SECURE_SETTINGS`. Without it, every
write fails and the target app still sees your Developer Options.

1. On the phone, enable **Developer options** and turn on **USB debugging** (or **Wireless
   debugging**).
2. Connect it to a computer with [adb](https://developer.android.com/tools/releases/platform-tools).
3. Run:

   ```
   adb shell pm grant com.android.geto android.permission.WRITE_SECURE_SETTINGS
   ```

4. Check it worked: `adb shell dumpsys package com.android.geto` should list
   `android.permission.WRITE_SECURE_SETTINGS: granted=true`.

The grant is permanent. It survives reboots, and it survives Geto turning USB and wireless
debugging off. You only need to repeat it after uninstalling Geto or clearing its data. If you try
to launch an app without the permission, Geto shows a dialog with this command.

## 2. Add settings for an app

1. Open the app in Geto and add the settings you want applied while it runs.
2. For a banking app, use these keys, all of type **Global**, with launch value `0` and revert
   value `1`:

   | Key                         | Hides                |
   |-----------------------------|----------------------|
   | `development_settings_enabled` | Developer options |
   | `adb_enabled`               | USB debugging        |
   | `adb_wifi_enabled`          | Wireless debugging   |

   Pinning an app with no saved settings adds these three for you.
3. `accessibility_enabled` is a **Secure** key. Set its type to Secure, or it will do nothing.
4. Untick a setting to skip it.

## 3. Launch the app

- **From Geto:** tap the app in Geto's list. Geto applies the settings first, then opens it.
- **Automatically:** pin the app (tap the pin icon on its row in the list). A background service applies the
  settings when the app comes to the front and restores the revert values when you leave. This
  needs **Usage access** for Geto (Settings → Special app access → Usage access). The service
  shows a notification while it runs.

Opening the app from your launcher without pinning it does not apply anything.

> [!NOTE]
> While the settings are applied, adb is off, so a wireless or USB adb connection drops. That is
> expected. The values return when you leave the app.

## Troubleshooting

- **The app still detects Developer options:** check that the permission is granted (step 1) and
  that you launched from Geto or pinned the app.
- **Settings did not come back:** open the app in Geto and leave it again, or turn them back on in
  Settings. They stay changed if the app is unpinned or Geto is killed while the app is open.
- **Pinned app does nothing:** check that Usage access is on and the service notification shows.

# Screenshots

<div style="width:100%; display:flex; justify-content:space-between;">

[<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width=19% alt="1">](fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg)
[<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width=19% alt="2">](fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg)
[<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width=19% alt="3">](fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg)
[<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width=19% alt="4">](fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg)
[<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width=19% alt="5">](fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg)
[<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg" width=19% alt="6">](fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg)
[<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.jpg" width=19% alt="6">](fastlane/metadata/android/en-US/images/phoneScreenshots/7.jpg)
[<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.jpg" width=19% alt="6">](fastlane/metadata/android/en-US/images/phoneScreenshots/8.jpg)
</div>

# License

**Geto** is licensed under the GNU General Public License v3.0. See the [license](LICENSE) for more
information.
