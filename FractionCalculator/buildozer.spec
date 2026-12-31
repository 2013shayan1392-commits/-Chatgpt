[app]
title = ماشین‌حساب
package.name = fractioncalculator
package.domain = com.shayan
source.dir = .
source.include_exts = py,png,jpg,kv,atlas,ttf,otf
version = 0.1.0
requirements = python3,kivy,arabic-reshaper,python-bidi
orientation = portrait
fullscreen = 0
icon.filename = %(source.dir)s/icon.png

# Android SDK configuration belongs in [app]; Buildozer ignores a separate [android] section.
android.api = 35
android.minapi = 24
android.archs = arm64-v8a, armeabi-v7a
android.sdk_path = /usr/local/lib/android/sdk
android.accept_sdk_license = True
android.skip_update = True

[buildozer]
log_level = 2
warn_on_root = 1
