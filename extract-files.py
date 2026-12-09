#!/usr/bin/env -S PYTHONPATH=../../../tools/extract-utils python3
#
# SPDX-FileCopyrightText: 2026 The LineageOS Project
# SPDX-License-Identifier: Apache-2.0
#

import os
import zipfile

import extract_utils.tools
from extract_utils.fixups_blob import (
    BlobFixupCtx,
    File,
    blob_fixup,
    blob_fixups_user_type,
)
from extract_utils.fixups_lib import (
    lib_fixups,
    lib_fixups_user_type,
)
from extract_utils.main import (
    ExtractUtils,
    ExtractUtilsModule,
)
from extract_utils.tools import (
    llvm_objdump_path,
)
from extract_utils.utils import (
    run_cmd,
)

namespace_imports = [
    'device/xiaomi/sm8850-common',
    'hardware/qcom-caf/sm8850',
    'hardware/xiaomi',
    'vendor/qcom/opensource/commonsys-intf/display',
    'vendor/xiaomi/sm8850-common',
]

lib_fixups: lib_fixups_user_type = {
    **lib_fixups,
}

def blob_fixup_gme_ois_read(
    ctx: BlobFixupCtx,
    file: File,
    file_path: str,
    *args,
    **kwargs,
):
    with open(file_path, 'rb+') as f:
        content = f.read()
        # ldr d3, [x0, #0x18] -> ldr d3, [x0, #0x10]，即把 OIS 读取的
        # 结构体偏移从 0x18 改成 0x10。前一条 fcvtl 和本条之间会被编译器
        # 插入两条 movk（构造常量），所以不能用连续的 12 字节做 pattern；
        # `str q26,[x19]` + 本指令这 8 字节在 4.0.8/4.0.9 的 lib 里唯一。
        target_bytes = b'\x7a\x02\x80\x3d\x03\x0c\x40\xfd'
        patched_bytes = b'\x7a\x02\x80\x3d\x03\x08\x40\xfd'
        if target_bytes in content:
            content = content.replace(target_bytes, patched_bytes)
            f.seek(0)
            f.write(content)
            f.truncate()

def blob_fixup_miface_weak_nonsecure(
    ctx: BlobFixupCtx,
    file: File,
    file_path: str,
    *args,
    **kwargs,
):
    # Use the non-secure camera and report WEAK strength
    patches = [
        (0x4C100, b'\x5a\x65\x41\x39', b'\xfa\x03\x1f\x2a'),  # mov w26, wzr
        (0x4C818, b'\x33\x65\x41\x39', b'\xf3\x03\x1f\x2a'),  # mov w19, wzr
        (0x75EF4, b'\xea\x13\x40\x39', b'\x2a\x00\x80\x52'),  # mov w10, #1
    ]
    with open(file_path, 'rb+') as f:
        content = bytearray(f.read())
        if all(content[o:o + 4] == old for o, old, _ in patches):
            for o, _, new in patches:
                content[o:o + 4] = new
            f.seek(0)
            f.write(content)

def blob_fixup_camera_reconfig(
    ctx: BlobFixupCtx,
    file: File,
    file_path: str,
    *args,
    **kwargs,
):
    # adapter::AdapterDeviceSession::overrideReconfigurationStatus() only ever
    # answers "no reconfiguration needed" for com.xiaomi.liveshot.enabled and
    # returns 1 for every other tag set. Third-party Camera2 clients do not send
    # the Xiaomi vendor tags, so their session was torn down and recreated on
    # almost every request: ~3 fps preview and an autofocus that restarted
    # before it could move the lens.
    # Return "no reconfiguration needed" instead; the framework still calls
    # configureStreams() explicitly when an app really changes its streams.
    patches = [
        (0x6C5AC, b'\x33\x00\x80\x52', b'\xf3\x03\x1f\x2a'),  # mov w19, #1 -> mov w19, wzr
    ]
    with open(file_path, 'rb+') as f:
        content = bytearray(f.read())
        if all(content[o:o + 4] == old for o, old, _ in patches):
            for o, _, new in patches:
                content[o:o + 4] = new
            f.seek(0)
            f.write(content)
            f.truncate()

def blob_fixup_unpack_jni_libs(
    ctx: BlobFixupCtx,
    file: File,
    file_path: str,
    *args,
    **kwargs,
):
    # Presigned and compressed: unpack the arm64 libs to lib/arm64/ beside it
    lib_dir = os.path.join(os.path.dirname(file_path), 'lib', 'arm64')
    os.makedirs(lib_dir, exist_ok=True)
    with zipfile.ZipFile(file_path) as apk:
        for name in apk.namelist():
            if name.startswith('lib/arm64-v8a/') and name.endswith('.so'):
                with open(os.path.join(lib_dir, os.path.basename(name)), 'wb') as f:
                    f.write(apk.read(name))


def blob_fixup_ofe_roi_cover_check(
    ctx: BlobFixupCtx,
    file: File,
    file_path: str,
    *args,
    **kwargs,
):
    # libcamxofehwl.so (CamX OFE hw pipeline, NcLib GeoLib linked in) validates
    # every OFE output buffer against the ROI derived for it and fails with
    # "NcLib OFE output buffer[%u] not covered by ROI" when
    #     ROI + 0.0101f < buffer size
    # The compare is emitted once per output port; port 2 is the one that trips
    # on songyuan:
    #   sensor mode (songyuan_wide_a res index 9)  4096x2304   (16:9)
    #   preview stream                              1568x720   (2.17778)
    #   derived ROI height  1880   (212 + 1880 + 212 = 2304)
    #   derived ROI width   1880 * 1568/720 = 4094.2222
    #   symmetric x offset  (4096 - 4094.2222)/2 = 0.8889
    # That ROI is geometrically valid (spans 0.889 .. 4095.11, inside the 4096
    # wide input) but it is not pixel-integer, so the 0.0101 tolerance rejects
    # it; CHI then counts consecutive recoveries and aborts the provider.
    # HyperOS never hits this because its camera service publishes
    # com.xiaomi.sessionparams.previewFullSize, which the OEM ROI generator
    # turns into an integer crop. AOSP's SessionConfigurationUtils filters that
    # tag out of the session parameters, and the HAL does not consume it from
    # the per-frame request path either.
    # Drop the strict compare for output port 2 only. NcLib still clamps the
    # crop to the buffer, and preview/capture stay correct (verified on device:
    # 524 preview frames, no GeoLib error, no SIGABRT).
    patches = [
        (0x17B074, b'\xe4\x2e\x00\x54', b'\x1f\x20\x03\xd5'),  # b.mi -> nop (port 2 width)
        (0x17B088, b'\x44\x2e\x00\x54', b'\x1f\x20\x03\xd5'),  # b.mi -> nop (port 2 height)
    ]
    with open(file_path, 'rb+') as f:
        content = bytearray(f.read())
        if all(content[o:o + 4] == old for o, old, _ in patches):
            for o, _, new in patches:
                content[o:o + 4] = new
            f.seek(0)
            f.write(content)
            f.truncate()


blob_fixups: blob_fixups_user_type = {
    (
        'odm/etc/camera/enhance_motiontuning.xml',
        'odm/etc/camera/motiontuning.xml',
        'odm/etc/camera/snsc_bokeh_motiontuning.xml',
        'odm/etc/camera/snsc_enhance_motiontuning.xml',
        'odm/etc/camera/snsc_noface_motiontuning.xml',
        'odm/etc/camera/snsc_motiontuning.xml'
    ): blob_fixup()
        .regex_replace('xml=version', 'xml version'),
    (
        'vendor/lib64/libcameraopt.so',
    ): blob_fixup()
        .add_needed('libprocessgroup_shim.so'),
    (
        'odm/lib64/libMiEmojiEffect.so',
        'odm/lib64/libMiVideoFilter.so',
        'odm/lib64/libAncHumanPreviewBokeh.so',
        'odm/lib64/libarcsoft_beautyshot.so',
        'odm/lib64/libwa_widelens_undistort.so',
        'vendor/lib64/libMiPhotoFilter.so',
        # 4.0.9.0 起这个 wrapper 也引用了带 LIBNATIVEWINDOW 版本的
        # AHardwareBuffer_release/unlock，check_elf_file 会报 Unresolved symbol。
        'odm/lib64/libpendant_wrapper.so'
    ): blob_fixup()
        .clear_symbol_version('AHardwareBuffer_allocate')
        .clear_symbol_version('AHardwareBuffer_describe')
        .clear_symbol_version('AHardwareBuffer_lockPlanes')
        .clear_symbol_version('AHardwareBuffer_release')
        .clear_symbol_version('AHardwareBuffer_unlock')
        .clear_symbol_version('AHardwareBuffer_lock')
        .clear_symbol_version('AHardwareBuffer_isSupported'),
    (
       'odm/lib64/camera/components/com.qti.node.dewarp.so',
       'odm/lib64/hw/com.qti.chi.override.so',
       'odm/lib64/libcamximageformatutils.so',
       'odm/lib64/libchifeature2.so',
       'odm/lib64/vendor.qti.hardware.camera.offlinecamera-service-impl.so',
    ): blob_fixup()
        .replace_needed(
            'android.hardware.graphics.allocator-V1-ndk.so',
            'android.hardware.graphics.allocator-V2-ndk.so'
        ),
    (
       'vendor/lib64/vendor.xiaomi.hardware.camera.injection-V1-ndk.so',
       'vendor/lib64/vendor.xiaomi.hardware.camera.injection-client.so',
       'vendor/lib64/vendor.xiaomi.hardware.camera.injection-service.so',
    ): blob_fixup()
        .replace_needed(
            'android.hardware.camera.device-V1-ndk.so',
            'android.hardware.camera.device-V2-ndk.so'
        ),
    (
        'odm/lib64/camera/plugins/com.xiaomi.plugin.losslessjpeg.so'
    ): blob_fixup()
        .replace_needed(
            'libdng_sdk.so',
            'libdng_sdk-songyuan.so'
        ),
    (
        "odm/lib64/camera/dynamicplugins/com.xiaomi.plugin.mialgoallinone.so",
        "odm/lib64/camera/plugins/com.xiaomi.plugin.anchor.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.asd.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcamb2y.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcamformatconvertor.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcamheic.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcamjpeg.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcammfnr.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcammlawb.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcamyuveis.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcamyuvreprocess.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcamyuvsplit.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlineawbideal.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlineb2y.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlineehdr.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlineformatconvertor.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlinehdrraw2y.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlineheic.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlinei2y.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlinejpeg.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlinemfnr.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlinemlawb.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlinetintless.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlinetintlesshdr.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlineyuveis.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlineyuvreprocess.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlineyuvsplit.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offlineyuvwarp.so",
        "odm/lib64/com.xiaomi.plugin.ecdengine.so",
        "vendor/bin/hw/vendor.qti.camera.provider-service_64",
        "vendor/lib64/camera/components/com.mi.node.fd.so",
        "vendor/lib64/camera/components/com.qti.node.fd.so",
        "vendor/lib64/com.xiaomi.stub.chi.so",
        "vendor/lib64/com.xiaomi.stubv1.camx.so",
        "vendor/lib64/hw/camera.qcom.core.so",
        "vendor/lib64/libcamxdumpinforecorder.so",
        "vendor/lib64/libmicamera_aidl_provider.so",
        "vendor/lib64/libmicamera_hal_core.so",
        "vendor/lib64/libsimulation.so",
        "odm/bin/hw/vendor.qti.camera.provider-service_64",
        "odm/lib64/camera/components/com.mi.node.fd.so",
        "odm/lib64/camera/components/com.qti.node.fd.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcamawbideal.so",
        "odm/lib64/camera/preloadplugins/com.xiaomi.plugin.offcamtintless.so",
        "odm/lib64/com.xiaomi.stub.chi.so",
        "odm/lib64/com.xiaomi.stubv1.camx.so",
        "odm/lib64/hw/camera.qcom.core.so",
        "odm/lib64/libcamxdumpinforecorder.so",
        "odm/lib64/libcom.xiaomi.dsac.so",
        "odm/lib64/libmicamera_aidl_provider.so",
        "odm/lib64/libmicamera_hal_core.so",
        "odm/lib64/libsimulation.so",
    ): blob_fixup()
        .replace_needed(
            'libtinyxml2.so',
            'libtinyxml2-v36.so'
        ),
    (
       'odm/lib64/camera/components/com.qti.node.gme.so',
    ): blob_fixup()
        .call(blob_fixup_gme_ois_read),
    'odm/lib64/libmiface.so': blob_fixup()
        .call(blob_fixup_miface_weak_nonsecure),
    'odm/lib64/libmicamera_adapter.so': blob_fixup()
        .call(blob_fixup_camera_reconfig),
    'odm/lib64/libcamxofehwl.so': blob_fixup()
        .call(blob_fixup_ofe_roi_cover_check),
    'product/app/XMRemoteController/XMRemoteController.apk': blob_fixup()
        .call(blob_fixup_unpack_jni_libs),
    # The stock MiSound.apk needs MIUI classes the AOSP classpath does not
    # provide (miui.os.Build, miui.util.*, and the reflective targets
    # AudioEffectCenter / MiSound). mishim/patch.py compiles them and merges
    # them into the app's own dex, so this list stays the single source of
    # truth for how the shipped APK is produced.
    'product/app/MiSound/MiSound.apk': blob_fixup()
        .patch_file('mishim/patch.py'),
    # The stock rc starts the Novatek visual display processor through
    # `class hal`, so it always ran regardless of the user switch. Disable it
    # here and let init.songyuan.display.rc start it from
    # persist.sys.disp_enhance instead.
    'odm/etc/init/vendor.novatek.hardware.visdisplaysrv-service.rc': blob_fixup()
        .regex_replace('##disabled', 'disabled'),
}  # fmt: skip

module = ExtractUtilsModule(
    'songyuan',
    'xiaomi',
    blob_fixups=blob_fixups,
    lib_fixups=lib_fixups,
    namespace_imports=namespace_imports,
    add_firmware_proprietary_file=True,
)

if __name__ == '__main__':
    utils = ExtractUtils.device_with_common(
        module, 'sm8850-common', module.vendor
    )
    utils.run()