#
# Copyright (C) 2026 The Android Open Source Project
#
# SPDX-License-Identifier: Apache-2.0
#

# LineageOS-named alias for rising_songyuan.mk.
#
# The device tree (and its README) predates the RisingOS port and documented
# `lunch lineage_songyuan-...`, so keep that target working while the actual
# product configuration - RisingOS base, GMS, Rising flags - stays defined in
# exactly one place, rising_songyuan.mk.
$(call inherit-product, device/xiaomi/songyuan/rising_songyuan.mk)

# Target name (TARGET_PRODUCT) and PRODUCT_NAME must agree here so that
# ro.product.name and the out/ path use the same name the caller asked for.
PRODUCT_NAME := lineage_songyuan
