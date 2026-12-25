# Notification Limit Expander

Xposed module for [Vector](https://github.com/JingMatrix/Vector) / LSPosed (modern API 101+) that
shows up to **50** notifications in an expanded group instead of 8. Support Android 11 (API 30) to
Android 17.

## Build

    ./gradlew assembleRelease

## Install

1. Install the APK and enable the module in Vector (scope: System UI, preselected).
3. Check the Vector log for `NotifLimitExpander`: `Active: expanded group limit 8 -> 50`.

## WhatsApp

WhatsApp only posts notifications for 7 chats. With **WhatsApp** ticked in the module's scope, this
is raised to 50. Force stop WhatsApp after enabling it. This runs code inside WhatsApp, which it could detect; untick it to
leave WhatsApp untouched. A WhatsApp update can break this hook; the module then logs an error and
WhatsApp keeps its own limit. Checked against WhatsApp 2.26.49.97.

## Notes

- Based on AOSP. Heavily modified OEM System UIs may not match; the module then logs an error.
- Android separately caps each app at 50 notifications, including the group summary.
- Collapsed groups still show the usual short preview.
