#
# Copyright (C) 2026 The Android Open Source Project
#
# SPDX-License-Identifier: Apache-2.0
#

# RisingOS product flavour for songyuan.
#
# The sibling uwu_songyuan.mk builds the "uwu" ROM from the same device tree.
# Both inherit device/xiaomi/songyuan/device.mk, so the hardware configuration
# lives in one place and only the ROM-side glue (base product, GMS, Rising
# flags, product identity) differs between the two files.

# Must be set before full_base_telephony.mk and the Lineage/Rising configs are
# inherited: it tells them this is a Lineage-derived product (keeps Lineage's
# APN list and prebuilt filters, skips the generic full_base_telephony APN).
LINEAGE_BUILD := true

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)

# Inherit from songyuan device.
$(call inherit-product, device/xiaomi/songyuan/device.mk)

# RisingOS flags. These are read while vendor/rising/config is evaluated, so
# they have to be set before common_full_phone.mk is inherited.
RISING_MAINTAINER := TYOPXN360
RISING_CHIPSET := Snapdragon® 8 Elite Gen 5
# These four are injected verbatim into PRODUCT_SYSTEM_DEFAULT_PROPERTIES by
# vendor/rising/config/version.mk, which is a whitespace-separated list, so the
# values must not contain spaces or they would turn into stray properties.
RISING_STORAGE := 256GB,512GB,1TB
RISING_RAM := 12GB,16GB
RISING_BATTERY_CAPACITY := 8050
RISING_DISPLAY := 1200x2608

WITH_GMS := true
PRODUCT_GMS_CLIENTID_BASE := android-xiaomi
TARGET_ENABLE_BLUR := true

# ro.rising.chipset / ro.rising.maintainer. Values are quoted on purpose:
# gen_build_prop.py collapses the list into whole key=value pairs, so spaces
# inside the quotes survive; the device.mk comment about space-free entries
# applies to the shell-generated partition props, not to these.
PRODUCT_BUILD_PROP_OVERRIDES += \
    RisingChipset="Snapdragon® 8 Elite Gen 5" \
    RisingMaintainer="TYOPXN360"

# songyuan ships Xiaomi's own face HAL (vendor mifaced) and its enrollment UI
# (SongyuanFaceEnroll, package org.lineageos.faceenroll - the activity named by
# SettingsOverlaySongyuan). Tell Rising not to install the generic AOSPA
# FaceUnlock APK and its own face HAL next to them.
TARGET_PROVIDES_FACE_UNLOCK_HAL := true

# Kernel is stock's prebuilt 6.12 image, so do not let the framework reject it
# over the target's kernel VINTF requirements.
PRODUCT_OTA_ENFORCE_VINTF_KERNEL_REQUIREMENTS := false

# Inherit some common RisingOS stuff (vendor/lineage/config/common.mk pulls in
# vendor/rising/config/rising.mk).
$(call inherit-product, vendor/lineage/config/common_full_phone.mk)

# GMS ships Google's WallpaperPicker, whose LOCAL_OVERRIDES_PACKAGES removes
# Lineage's ThemePicker (com.android.wallpaper). Its Pixel-only color pipeline
# never writes the system_palette/accent_color seed that our Lineage-based
# ThemeOverlayController needs, so wallpaper and manual color changes stay on
# the default palette. It is removed from vendor/gms/gms_full.mk by
# vendorsetup.sh because a PRODUCT_PACKAGES filter-out here cannot see module
# names that come from an inherited product node.
# Keep ThemePicker from common_mobile.mk.
PRODUCT_PACKAGES += ThemePicker

-include vendor/lineage-priv/keys/keys.mk

# MIUI Camera. Activates once its blobs are extracted:
#   device/xiaomi/songyuan-miuicamera/extract-files.py <stock dump>
ifneq ($(wildcard vendor/xiaomi/songyuan-miuicamera/songyuan-miuicamera-vendor.mk),)
$(call inherit-product, device/xiaomi/songyuan-miuicamera/device.mk)
endif

## Device identifier
PRODUCT_DEVICE := songyuan
PRODUCT_NAME := rising_songyuan
PRODUCT_BRAND := Redmi
PRODUCT_MODEL := M098FE
PRODUCT_MANUFACTURER := Xiaomi

# /system carries the reference-board identity from stock's build.prop while
# the real device identity lives on /odm. AOSP supports exactly this per-
# partition split via PRODUCT_SYSTEM_* (see the long note in uwu_songyuan.mk).
# Only the /system variant has an effect in gen_build_prop.py.
PRODUCT_SYSTEM_BRAND := Xiaomi
PRODUCT_SYSTEM_DEVICE := missi
PRODUCT_SYSTEM_MANUFACTURER := Xiaomi
PRODUCT_SYSTEM_MODEL := missi
PRODUCT_SYSTEM_NAME := missi

TARGET_SCREEN_HEIGHT := 2608
TARGET_SCREEN_WIDTH := 1200
TARGET_BOOT_ANIMATION_RES := 1080

# Songyuan uses the ST54L NFC controller. Remove NXP NFC packages and copy
# rules after all inherited products have been evaluated.
PRODUCT_PACKAGES := $(filter-out android.hardware.nfc2-service.nxp android.hardware.nqnfc-service.nxp nqnfcinfo nfc2-service-nxp.xml,$(PRODUCT_PACKAGES))
PRODUCT_COPY_FILES := $(filter-out vendor/xiaomi/sm8850-common/proprietary/odm/etc/init/nfc2-service-nxp.rc:odm/etc/init/nfc2-service-nxp.rc,$(PRODUCT_COPY_FILES))
