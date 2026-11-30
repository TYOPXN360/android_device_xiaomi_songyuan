#
# Copyright (C) 2024 The Android Open Source Project
#
# SPDX-License-Identifier: Apache-2.0
#

# Device capabilities must be declared before vendor/uwu/config/common.mk.
UWU_DEVICE_TYPE := phone
UWU_SUPPORTS_TELEPHONY := true

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)

# Inherit some common Lineage stuff.
$(call inherit-product, vendor/uwu/config/common.mk)

# Inherit from songyuan device.
$(call inherit-product, device/xiaomi/songyuan/device.mk)

# MIUI Camera. Activates once its blobs are extracted:
#   device/xiaomi/songyuan-miuicamera/extract-files.py <stock dump>
ifneq ($(wildcard vendor/xiaomi/songyuan-miuicamera/songyuan-miuicamera-vendor.mk),)
$(call inherit-product, device/xiaomi/songyuan-miuicamera/device.mk)
endif

## Device identifier
PRODUCT_DEVICE := songyuan
PRODUCT_NAME := uwu_songyuan
PRODUCT_BRAND := Redmi
PRODUCT_MODEL := M098FE
PRODUCT_MANUFACTURER := Xiaomi

# /system carries the reference-board identity in stock's build.prop while the
# real device identity lives on /odm. AOSP supports exactly this per-partition
# split via PRODUCT_SYSTEM_* (build/make/core/product.mk documents it as "used
# in place of the corresponding PRODUCT_* flags for the sysprops on /system").
PRODUCT_SYSTEM_BRAND := Xiaomi
PRODUCT_SYSTEM_DEVICE := missi
PRODUCT_SYSTEM_MANUFACTURER := Xiaomi
PRODUCT_SYSTEM_MODEL := missi
PRODUCT_SYSTEM_NAME := missi

# Stock exposes the marketing name through ro.product.marketname; apps such as
# the KernelSU manager read that first and only fall back to
# "<manufacturer> <brand> <model>" when it is empty (BakaSU
# HomeRuntimeRepository.getDeviceModel does exactly this). MIUI sets it at
# runtime, AOSP does not, so provide it from /system build.prop.
#
# AOSP's plat property_contexts has no rule for ro.product.marketname, so it
# would land on the default label and init would be denied; sepolicy/private/
# property_contexts labels it build_prop (public type, init may set it).
# Build.MODEL itself stays at the stock value M098FE.
PRODUCT_SYSTEM_PROPERTIES += \
    ro.product.marketname=REDMI K100 Pro Max

# Songyuan uses the ST54L NFC controller. Remove NXP NFC packages and copy
# rules after all inherited products have been evaluated.
PRODUCT_PACKAGES := $(filter-out android.hardware.nfc2-service.nxp android.hardware.nqnfc-service.nxp nqnfcinfo nfc2-service-nxp.xml,$(PRODUCT_PACKAGES))
PRODUCT_COPY_FILES := $(filter-out vendor/xiaomi/sm8850-common/proprietary/odm/etc/init/nfc2-service-nxp.rc:odm/etc/init/nfc2-service-nxp.rc,$(PRODUCT_COPY_FILES))
