#
# Copyright (C) 2026 The Android Open Source Project
#
# SPDX-License-Identifier: Apache-2.0
#

PRODUCT_MAKEFILES := \
    $(LOCAL_DIR)/rising_songyuan.mk \
    $(LOCAL_DIR)/lineage_songyuan.mk \
    $(LOCAL_DIR)/uwu_songyuan.mk

COMMON_LUNCH_CHOICES := \
    rising_songyuan-user \
    rising_songyuan-userdebug \
    rising_songyuan-eng \
    lineage_songyuan-user \
    lineage_songyuan-userdebug \
    lineage_songyuan-eng
