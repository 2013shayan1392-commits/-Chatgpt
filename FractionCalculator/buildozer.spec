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

# Pin python-for-android to a release using CPython 3.11.
# Newer floating revisions selected CPython 3.14 and produced unsupported cp314 wheels.
p4a.branch = v2024.01.21

[buildozer]
log_level = 2
warn_on_root = 1
