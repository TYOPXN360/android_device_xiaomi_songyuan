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

# 只有 /system 的这套 PRODUCT_<PART>_* 是 AOSP 支持的：build/soong/scripts/
# gen_build_prop.py 里只有 `if args.partition == "system"` 分支会把
# SystemBrand/SystemDevice/SystemManufacturer/SystemModel/SystemName 覆盖到
# 生成的 build.prop 上。其余分区没有对应变量，写了也无效（实测 build.prop
# 仍是全局值），所以其它分区的身份统一由 device.mk 的 DeviceProduct 控制。

# ro.product.marketname lives in configs/properties/system.prop, not in
# PRODUCT_SYSTEM_PROPERTIES: that variable is whitespace-separated, so a value
# with spaces gets split into separate entries. Build.MODEL stays at the stock
# value M098FE; the sepolicy rule for the property is in
# sepolicy/private/property_contexts.

# Songyuan uses the ST54L NFC controller. Remove NXP NFC packages and copy
# rules after all inherited products have been evaluated.
PRODUCT_PACKAGES := $(filter-out android.hardware.nfc2-service.nxp android.hardware.nqnfc-service.nxp nqnfcinfo nfc2-service-nxp.xml,$(PRODUCT_PACKAGES))
PRODUCT_COPY_FILES := $(filter-out vendor/xiaomi/sm8850-common/proprietary/odm/etc/init/nfc2-service-nxp.rc:odm/etc/init/nfc2-service-nxp.rc,$(PRODUCT_COPY_FILES))

# 本 flavour 带 GMS；开关由设备树显式打开。
WITH_GMS := true

# GMS 变种选择，仅在构建启用 GMS 时生效：
#   pico = 最精简：Play 商店/GMS 核心/Chrome，使用轻量 VelvetGo；
#          不含 Gmail、Files、Calendar、Photos、Gemini。
#   mini = 中等：pico + Gmail、Files、Calendar、完整 Velvet、壁纸 AI；
#          默认不含 Photos、Gemini、live 壁纸、ARCore。
#   full = 完整：mini + Photos、Gemini、Pixel AI、SafetyHub、无障碍、
#          TensorFlow 等；默认带 live 壁纸和 ARCore。
# 注：三者核心 GMS（Play 服务/商店/GSF）相同，只是附带应用不同。
# 必须在 WITH_GMS 赋值之后判断：同一 makefile 里的 ifeq 是立即求值。
GMS_VARIANT := full

# vendor/gms 只由 GMS 相关的 local manifest 提供，不带 GMS 的同步里没有这个目录。
# 所以按文件是否存在决定是否 inherit：目录不存在就跳过（lunch 不能因此失败）；
# 目录存在但对应变种文件缺失，才说明 GMS_VARIANT 写错了，此时仍然报错。
GMS_MAKEFILE := vendor/gms/gms_$(GMS_VARIANT).mk

ifeq ($(WITH_GMS),true)
  ifeq ($(wildcard $(GMS_MAKEFILE)),)
    ifeq ($(wildcard vendor/gms),)
      $(warning vendor/gms 不存在，跳过 GMS 变种 "$(GMS_VARIANT)")
    else
      $(error GMS_VARIANT 必须是 pico、mini 或 full，当前为 "$(GMS_VARIANT)")
    endif
  else
    $(call inherit-product, $(GMS_MAKEFILE))
  endif
endif
