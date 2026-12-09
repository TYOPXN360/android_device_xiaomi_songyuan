#
# SPDX-FileCopyrightText: The LineageOS Project
# SPDX-License-Identifier: Apache-2.0
#
"""Blob fixup that turns the stock MiSound.apk into the shimmed build.

It is driven by device/xiaomi/songyuan/extract-files.py:

    'product/app/MiSound/MiSound.apk': blob_fixup()
        .patch_file('mishim/patch.py'),

so `./extract-files.py` extracts the APK from the stock image and immediately
produces the shimmed, platform-signed build - there is no separate script that
has to be run afterwards and kept in sync with the extraction list.

Why a dex merge instead of a secondary dex: MiSound ships an R8-stripped Kotlin
runtime without kotlin.text, and it is not a multidex app, so the shim classes
have to live in the APK's own classes.dex.

The shim provides the MIUI classes the app expects:
  miui.os.Build, miui.util.FeatureParser, miui.util.HapticFeedbackUtil
  android.media.audiofx.AudioEffectCenter, ...MiSound (reflective targets)

It can also be run by hand against a pristine APK, which is handy while
iterating on the shim sources:

    python3 device/xiaomi/songyuan/mishim/patch.py /path/to/MiSound.apk
"""

import os
import shutil
import subprocess
import sys
import zipfile
from os import path

STUB_DIR = 'stub/android/media/audiofx'
KOTLIN_SOURCES = (
    'src/miui/os',
    'src/miui/util',
)
JAVA_SOURCES = (
    'src/android/media/audiofx',
    'src/com/miui/misound/bridge',
    'src/kotlin/jvm/internal',
)


def _sh(cmd, cwd=None):
    print('   $ ' + ' '.join(cmd))
    subprocess.run(cmd, cwd=cwd, check=True)


def _top_level(module_dir):
    # module_dir is device/xiaomi/songyuan
    return path.abspath(path.join(module_dir, '..', '..', '..'))


def _find_stock_apk(module_dir, apk_path):
    """The input must be the pristine stock build.

    Merging into an already shimmed dex would duplicate classes, so a shimmed
    input is rejected instead of silently producing a broken APK.
    """
    if apk_path and path.isfile(apk_path):
        return apk_path

    for candidate in (
        path.join(module_dir, 'mishim', 'base', 'MiSound-stock.apk'),
    ):
        if path.isfile(candidate):
            return candidate

    raise RuntimeError(
        'no pristine MiSound.apk: pass one as an argument or place it at '
        'mishim/base/MiSound-stock.apk'
    )


def _already_shimmed(apk_path):
    try:
        with zipfile.ZipFile(apk_path) as apk:
            dex = apk.read('classes.dex')
        return b'MiSoundShim' in dex or b'EffectRegistry' in dex
    except KeyError:
        return False


def build_shim(module_dir, stock_apk, out_apk):
    """Compile the shim classes, merge them into stock_apk and sign it."""
    top = _top_level(module_dir)
    mishim = path.join(module_dir, 'mishim')
    work = path.join(mishim, 'out', 'work')

    java_home = os.environ.get('JAVA_HOME', path.join(top, 'prebuilts/jdk/jdk21/linux-x86'))
    java = path.join(java_home, 'bin', 'java')
    javac = path.join(java_home, 'bin', 'javac')
    android_jar = path.join(top, 'prebuilts/sdk/current/public/android.jar')
    kotlinc = path.join(top, 'external/kotlinc/bin/kotlinc')
    host_bin = path.join(top, 'out/host/linux-x86/bin')
    d8 = path.join(host_bin, 'd8')
    zipalign = path.join(host_bin, 'zipalign')
    apksigner = path.join(host_bin, 'apksigner')
    platform_pk8 = path.join(top, 'vendor/uwu-priv/keys/platform.pk8')
    platform_pem = path.join(top, 'vendor/uwu-priv/keys/platform.x509.pem')

    env = dict(os.environ)
    env['JAVA_HOME'] = java_home
    env['PATH'] = path.join(java_home, 'bin') + os.pathsep + env.get('PATH', '')
    os.environ.update(env)

    shutil.rmtree(work, ignore_errors=True)
    for sub in ('stub', 'classes', 'dex', 'apk'):
        os.makedirs(path.join(work, sub))

    stub_out = path.join(work, 'stub')
    classes_out = path.join(work, 'classes')

    print('==> compiling compile-time stub')
    _sh(
        [javac, '-source', '17', '-target', '17', '-nowarn', '-d', stub_out]
        + sorted(
            path.join(mishim, STUB_DIR, f)
            for f in os.listdir(path.join(mishim, STUB_DIR))
            if f.endswith('.java')
        )
    )

    print('==> compiling shim classes (Kotlin)')
    kotlin_files = []
    for rel in KOTLIN_SOURCES:
        directory = path.join(mishim, rel)
        kotlin_files += sorted(
            path.join(directory, f)
            for f in os.listdir(directory)
            if f.endswith('.kt')
        )
    _sh(
        [
            kotlinc,
            '-cp',
            f'{stub_out}:{android_jar}',
            '-d',
            classes_out,
        ]
        + kotlin_files
    )

    print('==> compiling shim classes (Java)')
    java_files = []
    for rel in JAVA_SOURCES:
        directory = path.join(mishim, rel)
        java_files += sorted(
            path.join(directory, f)
            for f in os.listdir(directory)
            if f.endswith('.java')
        )
    _sh(
        [
            javac,
            '-source',
            '17',
            '-target',
            '17',
            '-nowarn',
            '-cp',
            f'{stub_out}:{android_jar}:{classes_out}',
            '-d',
            classes_out,
        ]
        + java_files
    )

    print('==> merging shim into the app dex')
    with zipfile.ZipFile(stock_apk) as apk:
        apk.extract('classes.dex', path.join(work, 'apk'))
    original_dex = path.join(work, 'apk', 'classes.dex')
    class_files = [
        path.join(root, f)
        for root, _dirs, files in os.walk(classes_out)
        for f in files
        if f.endswith('.class')
    ]
    _sh(
        [d8, '--lib', android_jar, '--lib', stub_out, '--min-api', '30',
         '--output', path.join(work, 'dex'), original_dex]
        + class_files
    )

    print('==> injecting the scene bridge service into the manifest')
    apktool = path.join(top, 'prebuilts/extract-tools/common/apktool/apktool.jar')
    apktool_dir = path.join(work, 'apktool')
    _sh([java, '-jar', apktool, 'd', '-s', '-f', '-o', apktool_dir, stock_apk])
    manifest = path.join(apktool_dir, 'AndroidManifest.xml')
    text = open(manifest, encoding='utf-8').read()
    service_tag = (
        '        <service '
        'android:name="com.miui.misound.bridge.MiSoundSceneService" '
        'android:exported="true"/>\n'
    )
    if 'MiSoundSceneService' not in text:
        text = text.replace('    </application>', service_tag + '    </application>', 1)
        open(manifest, 'w', encoding='utf-8').write(text)
    apktool_built = path.join(work, 'MiSound-apktool.apk')
    _sh([java, '-jar', apktool, 'b', '-f', '-o', apktool_built, apktool_dir])

    print('==> repacking with merged dex')
    merged_dex = path.join(work, 'dex', 'classes.dex')
    unsigned = path.join(work, 'MiSound-unsigned.apk')
    merged_data = open(merged_dex, 'rb').read()
    with zipfile.ZipFile(apktool_built) as zin, zipfile.ZipFile(
        unsigned, 'w', zipfile.ZIP_DEFLATED
    ) as zout:
        for item in zin.infolist():
            buf = zin.read(item.filename)
            if item.filename == 'classes.dex':
                buf = merged_data
            info = zipfile.ZipInfo(item.filename, date_time=item.date_time)
            info.compress_type = item.compress_type
            info.external_attr = item.external_attr
            info.create_system = item.create_system
            zout.writestr(info, buf)

    print('==> aligning and signing with the platform key')
    aligned = path.join(work, 'MiSound-aligned.apk')
    _sh([zipalign, '-p', '-f', '4', unsigned, aligned])
    _sh(
        [
            apksigner,
            'sign',
            '--key',
            platform_pk8,
            '--cert',
            platform_pem,
            '--out',
            out_apk,
            aligned,
        ]
    )

    return out_apk


def patch_apk(module_dir, apk_path):
    if _already_shimmed(apk_path):
        raise RuntimeError(
            f'{apk_path} is already shimmed; the fixup needs the stock build'
        )

    out_apk = path.join(module_dir, 'mishim', 'out', 'MiSound.apk')
    os.makedirs(path.dirname(out_apk), exist_ok=True)
    build_shim(module_dir, apk_path, out_apk)

    # Overwrite the extracted blob in place: the extraction pipeline expects the
    # fixup to leave the final artifact at file_path.
    shutil.copyfile(out_apk, apk_path)
    print(f'==> shimmed {apk_path}')
    return apk_path


def blob_fixup(ctx, file, file_path, *_args, **_kwargs):
    """Entry point used by extract-files.py (blob_fixup().patch_file(...))."""
    module_dir = ctx.module_dir
    patch_apk(module_dir, file_path)
    return True


if __name__ == '__main__':
    if len(sys.argv) != 2:
        print(f'usage: {sys.argv[0]} <stock MiSound.apk>', file=sys.stderr)
        raise SystemExit(2)

    module = path.dirname(path.abspath(__file__))
    device = path.dirname(module)  # device/xiaomi/songyuan
    target = _find_stock_apk(device, sys.argv[1])
    print(f'==> input {target}')
    print(f'==> output {patch_apk(device, target)}')
