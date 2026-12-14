#
# Copyright (C) 2026 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#

# Pin BUILD_NUMBER to the value stock ships as ro.build.version.incremental.
#
# build/soong/ui/build/config.go falls back to "eng.<first 6 chars of user>"
# (e.g. eng.tyopxn) when BUILD_NUMBER is unset, and
# build/make/core/sysprop.mk then turns ro.<part>.build.version.incremental
# into a Unix timestamp because that value starts with "eng.". Either way the
# trailing field of every ro.<part>.build.fingerprint stops matching the
# fingerprint Google recorded during Play certification, so Play Integrity
# reports only BASIC_INTEGRITY while DEVICE_INTEGRITY fails.
#
# Stock's /system/build.prop carries:
#     ro.build.version.incremental=17OS4.0.261120.205007424.QCPECN.S
# Keep it identical. The per-partition brand/product/device fields already
# match stock: PRODUCT_SYSTEM_* mirrors the reference-board identity that
# stock keeps on /system, while the real device identity lives on /odm.
#
# It has to be an environment variable: BUILD_NUMBER is a KATI_obsolete_var
# (build/make/core/main.mk), so setting it from a makefile does nothing and
# Soong reads it straight out of the environment
# (ret.environ.Get("BUILD_NUMBER")). build/envsetup.sh sources
# device/*/*/vendorsetup.sh (and vendor/*), which puts the value in place
# before lunch. It lives in the device tree so the vendor cleanup step of
# extract-files.py cannot delete it.
#
# Changing it invalidates out/soong/build_number.txt, which Soong rewrites on
# the next build.
export BUILD_NUMBER=17OS4.0.261120.205007424.QCPECN.S

# Some ROM builds do not pick this up from the product makefile environment;
# export it here so the kernel headers tarball is always found.
export TARGET_PREBUILT_KERNEL_HEADERS=device/xiaomi/songyuan-kernel/kernel-headers.tar.gz

# GMS ships WallpaperPickerGoogleRelease (com.google.android.apps.wallpaper).
# Its Android.mk puts ThemePicker in LOCAL_OVERRIDES_PACKAGES, so the AOSP
# picker (com.android.wallpaper) is never installed, and its Pixel-only color
# picker writes a payload that Rising's ThemeOverlayController does not use.
# The AOSP icon-pack RROs in vendor/addons target com.android.wallpaper; with
# that package missing they sit in STATE_MISSING_TARGET and every
# OverlayManager commit from ThemeOverlayApplier dies with TARGET_NOT_FOUND,
# which makes *all* theme/color changes silently no-op.
#
# A PRODUCT_PACKAGES filter-out in rising_songyuan.mk cannot remove it: at that
# point PRODUCT_PACKAGES still contains "@inherit:" markers for the GMS product
# node, not the expanded module name. Strip it from the GMS list here instead;
# source_vendorsetup() runs before lunch/build, so this survives repo sync.
GMS_FULL_MK="$(gettop)/vendor/gms/gms_full.mk"
if [ -f "$GMS_FULL_MK" ] && grep -q 'WallpaperPickerGoogleRelease \\' "$GMS_FULL_MK"; then
    sed -i -E '/^[[:space:]]*WallpaperPickerGoogleRelease[[:space:]]*\\[[:space:]]*$/d' "$GMS_FULL_MK"
fi
