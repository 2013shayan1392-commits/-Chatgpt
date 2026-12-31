[app]
title = Fraction Calculator
package.name = fractioncalculator
package.domain = com.shayan
source.dir = .
source.include_exts = py,png,jpg,kv,atlas,ttf,otf
version = 0.1.0
requirements = python3,kivy,arabic-reshaper,python-bidi
orientation = portrait
fullscreen = 0

[buildozer]
log_level = 2
warn_on_root = 1

[android]
android.api = 35
android.minapi = 23
android.archs = arm64-v8a, armeabi-v7a
android.accept_sdk_license = True
