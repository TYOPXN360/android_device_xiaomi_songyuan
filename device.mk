
#
# Copyright (C) 2026 The Android Open Source Project
#
# SPDX-License-Identifier: Apache-2.0
#

# Audio (above the common inherit: the first PRODUCT_COPY_FILES entry for a
# destination wins, and common installs the AOSP volume tables)
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/audio/default_volume_tables.xml:$(TARGET_COPY_OUT_VENDOR)/etc/default_volume_tables.xml \
    $(LOCAL_PATH)/configs/audio/resourcemanager_canoe_mtp.xml:$(TARGET_COPY_OUT_VENDOR)/etc/audio/sku_canoe/resourcemanager_canoe_mtp.xml \
    $(LOCAL_PATH)/configs/audio/libdev_speaker.so:$(TARGET_COPY_OUT_VENDOR)/lib64/libdev_speaker.so

# The common tree also installs a generic sensor list. HalProxy reads both the
# vendor and ODM lists, so install the China list in vendor before common.mk is
# inherited; the first PRODUCT_COPY_FILES entry wins.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/sensors/hals.conf:$(TARGET_COPY_OUT_VENDOR)/etc/sensors/hals.conf


# Play device certification / Play Integrity: report stock's build fingerprint
# instead of the uwu one. With the uwu identity
# (Redmi/uwu_songyuan/songyuan:...eng.tyopxn) Google Play treats the device as
# uncertified.
#
# Stock keeps the global build identity in /product/etc/build.prop (loaded
# last by init): ro.build.user=builder, ro.build.host=pangu-...,
# ro.build.version.incremental=OS4.0.9.0.XGNCNXM, and the matching
# ro.build.description/flavor. The global fingerprint therefore uses that
# product-side incremental (OS4.0.9.0.XGNCNXM), not the /system one
# (17OS4.0...QCPECN.S) - /system only carries ro.system.build.fingerprint.
# BuildFingerprint must stay free of spaces:
# the legacy sysprop.mk rule emits /vendor/build.prop as a plain shell
# assignment, so a space in the value breaks the assignment, every override
# silently falls back to the default for that partition, and the resulting
# cross-partition mismatch hangs the device in init before surfaceflinger and
# adbd. That is exactly what a previous BuildDesc entry caused.
#
# BuildFingerprint only fixes the global ro.build.fingerprint. It must NOT be
# the sole source for the per-partition values: it applies to every partition
# at once, which flattens the differences stock actually ships (system and
# system_ext are the reference-board "missi" identity, product is "miproduct",
# vendor/odm stay on the 16-era build since those images are still stock's).
# Flattening them produces a combination that never existed on a certified
# device, so each partition is pinned to its own stock value below.
#
# DeviceProduct replaces the build name (uwu_songyuan) with the device name that
# stock reports. gen_build_prop.py feeds it into ro.product.<part>.name and into
# ro.build.flavor / ro.build.description, and sysprop.mk uses the same shell
# variable for the partitions it still generates, so both paths agree. /system
# is unaffected: gen_build_prop.py overwrites DeviceProduct with SystemName
# before writing, which is how the missi identity above survives.
#
# Every entry here must stay free of spaces - the list is executed as a shell
# assignment, so one space silently drops all of them. DeviceProduct also feeds
# BUILD_FINGERPRINT, but BuildFingerprint below overrides that, so the
# fingerprint keeps its stock value.
PRODUCT_BUILD_PROP_OVERRIDES += \
    BuildFingerprint=Redmi/songyuan/songyuan:17/CP2A.260605.016/OS4.0.9.0.XGNCNXM:user/release-keys \
    DeviceProduct=songyuan \
    BuildFlavor=miproduct_songyuan-user

# ro.build.description is the human-readable twin of the fingerprint. It is
# composed from DeviceProduct *before* the override list is applied, so it still
# carries the build name even with DeviceProduct set.
#
# It cannot be pinned from PRODUCT_*_PROPERTIES: those lists are whitespace
# separated, so the value would be split into "ro.build.description=missi-user"
# plus stray words (observed). It also cannot go through BuildDesc, which *is*
# in the shell-assignment override list. So it lives in
# configs/properties/system.prop (TARGET_SYSTEM_PROP), which is appended
# verbatim; post_process_props.py then drops the generated "?=" line in favour
# of ours, the same way the per-partition fingerprints are overridden.

# Stock's per-partition fingerprints, copied verbatim from its build.prop files.
# sysprop.mk writes ro.<part>.build.fingerprint with "?=", so these land later
# with "=" and win. Values must track stock exactly; the vendor/odm ones stay on
# the 16-era string because those partitions still carry stock's images.
PRODUCT_SYSTEM_PROPERTIES += \
    ro.system.build.fingerprint=Xiaomi/missi/missi:17/CP2A.260605.016/17OS4.0.261120.205007424.QCPECN.S:user/release-keys

PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.system_ext.build.fingerprint=Xiaomi/missi/missi:17/CP2A.260605.016/17OS4.0.261120.205007424.QCPECN.S:user/release-keys

PRODUCT_PRODUCT_PROPERTIES += \
    ro.product.build.fingerprint=Xiaomi/songyuan/miproduct:17/CP2A.260605.016/OS4.0.9.0.XGNCNXM:user/release-keys

PRODUCT_VENDOR_PROPERTIES += \
    ro.vendor.build.fingerprint=Xiaomi/mivendor/mivendor:16/BQ2A.260225.001-BP2A.250705.008/OS4.0.9.0.XGNCN:user/release-keys

PRODUCT_ODM_PROPERTIES += \
    ro.odm.build.fingerprint=Redmi/songyuan/songyuan:16/BQ2A.260225.001-BP2A.250705.008/OS4.0.9.0.XGNCN:user/release-keys

# Inherit from sm8650-common
$(call inherit-product, device/xiaomi/sm8850-common/common.mk)

# The common product's speaker module is the international blob; the device
# copy above is the matching OS4 implementation for this RM configuration.
PRODUCT_PACKAGES := $(filter-out libdev_speaker,$(PRODUCT_PACKAGES))

# Device-specific proprietary ODM blobs (audio firmware, sensors, and tuning).
$(call inherit-product, vendor/xiaomi/songyuan/songyuan-vendor.mk)

# Camera/sensor protobuf ABI: the China OS4 camera core requires
# sns_shkcam_config, which the common international blob does not export.
PRODUCT_PACKAGES := $(filter-out libsensinghubapi-prop,$(PRODUCT_PACKAGES))
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/camera/libsensinghubapi-prop.so:$(TARGET_COPY_OUT_VENDOR)/lib64/libsensinghubapi-prop.so

PRODUCT_PACKAGES += \
    android.hardware.graphics.allocator-V1-ndk.vendor \
    vendor.qti.hardware.camera.offlinecamera-V2-ndk.vendor

# Stock IFAAService: the tree's Kotlin reimplementation only links the HIDL
# mlipay interface, which this platform does not ship, so IFAA (Alipay
# fingerprint payment) could never reach the HAL. See prebuilt/IFAAService.
PRODUCT_PACKAGES += IFAAServiceStock

# Display
# songyuan's composer-service links composer3-V4-ndk; sm8850-common installs
# V1, which is what popsicle's build of the same service needs.
PRODUCT_PACKAGES += \
    vendor.qti.hardware.display.composer3-V4-ndk.vendor

# Euicc
# XiaomiEsimSwitcher provides the only path that powers the eSIM on: its toggle
# calls onHookUimPowerReqEx + onSetEsimStatus, which write the enable state to
# modem EFS and bring up the chip's PMIC rail. The eUICC is otherwise unpowered,
# which is why every slot reports mIsEuicc=false with an empty EID and no LPA
# can find it. See the local patch in hardware/xiaomi: the status *getter* hangs
# on this device and had to be kept off the settings screen's load path.
PRODUCT_PACKAGES += \
    XiaomiEuicc \
    XiaomiEsimSwitcher

# OpenEUICC, built from source (packages/apps/OpenEUICC). It ships its own
# privapp allowlist and liblpac-jni.
PRODUCT_PACKAGES += \
    OpenEUICC

# Declare the eUICC features so EuiccManager exists and the EuiccGoogle LPA can
# start (TelephonyFrameworkInitializer gates EUICC_SERVICE on this). The LPA
# then reports "Cannot find Euicc on device" because no slot is exposed as an
# eUICC -- a graceful error rather than a reboot.
PRODUCT_COPY_FILES += \
    frameworks/native/data/etc/android.hardware.telephony.euicc.mep.xml:$(TARGET_COPY_OUT_VENDOR)/etc/permissions/android.hardware.telephony.euicc.mep.xml

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/permissions/privapp-permissions-euiccgoogle.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/privapp-permissions-euiccgoogle.xml

# XiaomiParts and SongyuanMusicLight are privileged apps on system_ext.  Their
# signature|privileged permissions must be allowlisted, otherwise system_server
# aborts in AppIdPermissionPolicy.onSystemReady() on user builds.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/permissions/privapp-permissions-xiaomi-ext.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-xiaomi-ext.xml \
    $(LOCAL_PATH)/configs/permissions/hiddenapi-ifaa.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/sysconfig/hiddenapi-ifaa.xml


# Properties
# odm_CN.prop / odm_GL.prop are no longer installed: the build.prop import that
# selected them never expanded ${ro.boot.hwc}, so they had no effect. Their values
# are folded into configs/properties/odm.prop (CN SKU); a GL variant needs its own
# lunch target.

# Updater: OTA feed (zips on SourceForge), see github.com/AlexZorzi/songyuan-ota
ifeq ($(wildcard vendor/extras/evolution.mk),)
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    lineage.updater.uri=https://raw.githubusercontent.com/AlexZorzi/songyuan-ota/main/{device}.json
else
PRODUCT_PACKAGES += \
    EvolutionUpdaterOverlaySongyuan
endif

# Soong namespaces
PRODUCT_SOONG_NAMESPACES += \
    $(LOCAL_PATH)

# Init
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/init/init.songyuan.rc:$(TARGET_COPY_OUT_VENDOR)/etc/init/init.songyuan.rc \
    $(LOCAL_PATH)/configs/init/init.songyuan.display.rc:$(TARGET_COPY_OUT_SYSTEM)/etc/init/init.songyuan.display.rc \
    $(LOCAL_PATH)/configs/init/tee-supplicant.rc:$(TARGET_COPY_OUT_ODM)/etc/init/tee-supplicant.rc

# MiTEE: oemvm only (trustedvm's kernel lives on a partition we don't mount)
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/qcvm/qcvm_config.json:$(TARGET_COPY_OUT_VENDOR)/etc/qcvm_config.json

# Face (mifaced, MiTEE face TA)
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/init/miface.rc:$(TARGET_COPY_OUT_ODM)/etc/init/miface.rc \
    $(LOCAL_PATH)/configs/permissions/signature-permissions-faceenroll.xml:$(TARGET_COPY_OUT_ODM)/etc/permissions/signature-permissions-faceenroll.xml \
    frameworks/native/data/etc/android.hardware.biometrics.face.xml:$(TARGET_COPY_OUT_VENDOR)/etc/permissions/android.hardware.biometrics.face.xml

PRODUCT_PACKAGES += \
    android.hardware.biometrics.face-V4-ndk.vendor \
    SongyuanFaceEnroll

# Rear LED music light (service and boot receiver; settings are in XiaomiParts)
PRODUCT_PACKAGES += \
    SongyuanMusicLight

# MiSound / Ozo audio effect blobs are declared in
# vendor/xiaomi/songyuan/proprietary-files.txt, so Android.bp and
# songyuan-vendor.mk are generated from it. Do not add them here by hand.
# ozonotify-1.0.xml is deliberately absent from the list: the HAL is
# Xiaomi-private and not in the AOSP framework compatibility matrix, which
# would fail check_target_files_vintf and block OTA packaging.

# Mi Remote (JNI libs unpacked from the presigned APK by extract-files.py)
PRODUCT_COPY_FILES += \
    $(call find-copy-subdir-files,*.so,vendor/xiaomi/songyuan/proprietary/product/app/XMRemoteController/lib/arm64,$(TARGET_COPY_OUT_PRODUCT)/app/XMRemoteController/lib/arm64)

# Lights (rear AW21024 LED). The driver and the LED only exist on songyuan, so
# both the HAL and the settings page live in this device tree.
PRODUCT_PACKAGES += \
    android.hardware.light-service.sm8850 \
    XiaomiParts

# Overlays
PRODUCT_PACKAGES += \
    ApertureOverlaySongyuan \
    FrameworksResSongyuan \
    LineageSDKResSongyuan \
    NfcOverlaySongyuan \
    SongyuanEuiccOverlay \
    SettingsOverlaySongyuan \
    SettingsProviderOverlaySongyuan \
    SystemUIResSongyuan


# Properties stock keeps in mi_ext/etc/build.prop. mi_ext folds into system_ext
# on this build, and that channel is the one that actually takes effect: a bare
# ro.product.* key in a vendor build.prop is silently ignored, verified on
# device.
#
# Deliberately left out: the MIUI version strings (ro.mi.os.version.*,
# ro.mi.xms.version.incremental, ro.ai.os.version.*, ro.build.version.incremental)
# which are stock ROM bookkeeping, ro.vendor.build.ab_ota_partitions which this
# build generates itself, and ro.product.mod_device which the MIUI camera tree
# owns.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.miui.build.region=cn \
    ro.boot.monitor=true \
    ro.fling.optimize.sf.device=true \
    ro.mi.os.custfeatureresolve=true \
    ro.miui.support.system.app.uninstall.v2=true \
    ro.ai.transparent.sandbox.enabled=true \
    ro.config.WlanAntTunerPolicy=3 \
    ro.wifi.tvendor.disable1=true \
    ro.com.google.clientidbase=android-xiaomi \
    ro.com.google.clientidbase.ms=android-xiaomi \
    ro.logd.size.crash=256K \
    ro.logd.size.events=1M \
    ro.logd.size.kernel=64K \
    ro.logd.size.security=64K \
    persist.sys.power_mode_support=true \
    persist.sys.pre_startup=true \
    persist.sys.support_power_seg_bpf_track=true \
    persist.vendor.camera.gesture.emoji.support=1 \
    persist.audio.video.large_jpegopt_enable=1 \
    persist.audio.laggy.detect.enable=100 \
    bluetooth.device_id.product_id=0x1200 \
    bluetooth.device_id.vendor_id=0x038F

# HDR brightness needs a per-display configuration: DisplayDeviceConfig only
# takes its high brightness mode data from display_id_<id>.xml, and
# copyUninitializedValuesFromSecondaryConfig (the default.xml fallback) only
# carries the density mapping. Stock ships one identical reference file for
# seven other display ids; this is that file, for our panel, plus the quirk that
# is required because the SDM backlight path does not advertise
# DisplayCapability::BRIGHTNESS.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/displayconfig/display_id_4630947002586003091.xml:$(TARGET_COPY_OUT_VENDOR)/etc/displayconfig/display_id_4630947002586003091.xml

# Region properties. Stock keeps these in /system_ext/etc/cust/cn/cust.prop and
# applies them through its customization service; without them MIUICamera decides
# it is running on a global build and loads the global camera configuration,
# while the vendor tuning data here is the China one. That mismatch is what makes
# the SAT multi camera reprocess path compute an output ROI outside the buffer and
# abort the camera provider when the aspect ratio is switched to full screen.
# Verified on stock: app_config_region=CN in the camera's own preferences.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.miui.region=CN \
    ro.miui.mcc=9460 \
    ro.miui.mnc=9999 \
    ro.miui.cust_variant=cn \
    ro.miui.cust_hardware=V1 \
    ro.vendor.miui.region=CN \
    ro.vendor.miui.mcc=9460 \
    ro.vendor.miui.mnc=9999 \
    ro.vendor.miui.cust_variant=cn \
    ro.vendor.miui.cust_hardware=V1

# Ship the customization data itself as well, so anything that reads the
# directory keeps working.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/cust/cn/cust.prop:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/cust/cn/cust.prop


# Thales ST54L StrongBox: keep RKP-only provisioning for strongbox, as stock does.
PRODUCT_PRODUCT_PROPERTIES += remote_provisioning.strongbox.rkp_only=true

# stock 的 ro.build.characteristics=nosdcard（AOSP 默认是 "default"）。
# 该属性由 gen_build_prop.py 用 AAPTCharacteristics（源自 PRODUCT_CHARACTERISTICS）
# 生成，手写进 product.prop 会与生成值重复导致构建失败，所以用变量设置。
PRODUCT_CHARACTERISTICS := nosdcard
