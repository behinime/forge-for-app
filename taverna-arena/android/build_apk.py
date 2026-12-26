#!/usr/bin/env python3
"""Minimal APK builder without the Android SDK.

Writes a binary AndroidManifest.xml and a tiny resources.arsc (one icon),
then packs them with classes.dex, the icon and assets into an aligned,
unsigned APK. Signing is done separately with apksig.
"""
import struct, sys, zipfile, os

PKG = "it.simone.arena"
APP_LABEL = "Taverna Arena"
VERSION_CODE = int(os.environ.get("VERSION_CODE", "1"))
VERSION_NAME = os.environ.get("VERSION_NAME", "2.0")
MIN_SDK, TARGET_SDK = 26, 34
ICON_ID = 0x7F010000
THEME_MATERIAL_NOACTIONBAR = 16974382

ANDROID_NS = "http://schemas.android.com/apk/res/android"
ATTR = {
    "theme": 0x01010000, "label": 0x01010001, "icon": 0x01010002, "name": 0x01010003,
    "exported": 0x01010010, "screenOrientation": 0x0101001E, "configChanges": 0x0101001F,
    "minSdkVersion": 0x0101020C, "versionCode": 0x0101021B, "versionName": 0x0101021C,
    "windowSoftInputMode": 0x0101022B, "targetSdkVersion": 0x01010270,
    "allowBackup": 0x01010280, "hardwareAccelerated": 0x010102D3, "extractNativeLibs": 0x010104EA, "largeHeap": 0x0101035A, "drawable": 0x01010199,
}
T_REF, T_STRING, T_DEC, T_HEX, T_BOOL = 0x01, 0x03, 0x10, 0x11, 0x12


def pad4(b):
    return b + b"\0" * ((4 - len(b) % 4) % 4)


def string_pool(strings, utf8=False):
    offsets, data = [], b""
    for s in strings:
        offsets.append(len(data))
        if utf8:
            enc = s.encode("utf-8")
            assert len(s) < 128 and len(enc) < 128
            data += bytes([len(s), len(enc)]) + enc + b"\0"
        else:
            enc = s.encode("utf-16-le")
            data += struct.pack("<H", len(s)) + enc + b"\0\0"
    data = pad4(data)
    header_size = 28
    strings_start = header_size + 4 * len(strings)
    size = strings_start + len(data)
    flags = 0x100 if utf8 else 0
    return (struct.pack("<HHIIIIII", 0x0001, header_size, size, len(strings), 0, flags, strings_start, 0)
            + b"".join(struct.pack("<I", o) for o in offsets) + data)


# ---------------------------------------------------------------- manifest
def build_adaptive_icon():
    A = ANDROID_NS
    return build_binary_xml(("adaptive-icon", [], [
        ("background", [(A, "drawable", T_REF, ICON_ID + 2)], []),
        ("foreground", [(A, "drawable", T_REF, ICON_ID + 1)], []),
    ]))


def build_manifest():
    # element tree: (tag, [(ns, name, type, value)], children)
    A = ANDROID_NS
    tree = ("manifest", [
        (A, "versionCode", T_DEC, VERSION_CODE),
        (A, "versionName", T_STRING, VERSION_NAME),
        (None, "package", T_STRING, PKG),
    ], [
        ("uses-sdk", [(A, "minSdkVersion", T_DEC, MIN_SDK), (A, "targetSdkVersion", T_DEC, TARGET_SDK)], []),
        ("uses-permission", [(A, "name", T_STRING, "android.permission.INTERNET")], []),
        ("application", [
            (A, "theme", T_REF, THEME_MATERIAL_NOACTIONBAR),
            (A, "label", T_STRING, APP_LABEL),
            (A, "icon", T_REF, ICON_ID),
            (A, "allowBackup", T_BOOL, True),
            (A, "hardwareAccelerated", T_BOOL, True),
            (A, "extractNativeLibs", T_BOOL, True),
            (A, "largeHeap", T_BOOL, True),
        ], [
            ("activity", [
                (A, "name", T_STRING, PKG + ".MainActivity"),
                (A, "exported", T_BOOL, True),
                (A, "screenOrientation", T_DEC, 1),          # portrait
                (A, "configChanges", T_HEX, 0x0FB0),           # orientation|screenSize|keyboard...|uiMode
                (A, "windowSoftInputMode", T_HEX, 0x10),       # adjustResize
            ], [
                ("intent-filter", [], [
                    ("action", [(A, "name", T_STRING, "android.intent.action.MAIN")], []),
                    ("category", [(A, "name", T_STRING, "android.intent.category.LAUNCHER")], []),
                ]),
            ]),
        ]),
    ])
    return build_binary_xml(tree)


def build_binary_xml(tree):
    # attribute names with resource ids go first in the pool
    attr_names = []
    def collect_attrs(node):
        for ns, name, _, _ in node[1]:
            if ns and name not in attr_names:
                attr_names.append(name)
        for c in node[2]:
            collect_attrs(c)
    collect_attrs(tree)
    attr_names.sort(key=lambda n: ATTR[n])
    strings = list(attr_names)

    def idx(s):
        if s not in strings:
            strings.append(s)
        return strings.index(s)

    idx("android"); idx(ANDROID_NS)
    def collect_strings(node):
        idx(node[0])
        for ns, name, t, v in node[1]:
            idx(name)
            if t == T_STRING:
                idx(v)
        for c in node[2]:
            collect_strings(c)
    collect_strings(tree)

    NONE = 0xFFFFFFFF
    body = b""
    line = [1]

    def chunk(t, payload_after_header):
        hdr = struct.pack("<HHI", t, 16, 16 + len(payload_after_header))
        return hdr

    def ns_chunk(t):
        return struct.pack("<HHIII", t, 16, 24, line[0], NONE) + struct.pack("<II", idx("android"), idx(ANDROID_NS))

    def emit(node):
        nonlocal body
        tag, attrs, children = node
        def sort_key(a):
            ns, name, _, _ = a
            return ATTR.get(name, 0xFFFFFFFF) if ns else 0xFFFFFFFF
        attrs = sorted(attrs, key=sort_key)
        ab = b""
        for ns, name, t, v in attrs:
            ns_i = idx(ANDROID_NS) if ns else NONE
            if t == T_STRING:
                raw, data = idx(v), idx(v)
            elif t == T_BOOL:
                raw, data = NONE, (0xFFFFFFFF if v else 0)
            else:
                raw, data = NONE, v
            ab += struct.pack("<IIIHBBI", ns_i, idx(name), raw, 8, 0, t, data)
        ext = struct.pack("<IIHHHHHH", NONE, idx(tag), 0x14, 0x14, len(attrs), 0, 0, 0)
        payload = ext + ab
        body += struct.pack("<HHIII", 0x0102, 16, 16 + len(payload), line[0], NONE) + payload
        line[0] += 1
        for c in children:
            emit(c)
        body += struct.pack("<HHIII", 0x0103, 16, 24, line[0], NONE) + struct.pack("<II", NONE, idx(tag))
        line[0] += 1

    start_ns = ns_chunk(0x0100)
    emit(tree)
    end_ns = ns_chunk(0x0101)

    pool = string_pool(strings)
    resmap = struct.pack("<HHI", 0x0180, 8, 8 + 4 * len(attr_names)) + b"".join(struct.pack("<I", ATTR[n]) for n in attr_names)
    content = pool + resmap + start_ns + body + end_ns
    return struct.pack("<HHI", 0x0003, 8, 8 + len(content)) + content


# ---------------------------------------------------------------- resources.arsc
def build_arsc(paths):
    """paths: [launcher png, launcher adaptive xml, fg png, bg png]"""
    global_pool = string_pool(paths, utf8=True)
    type_pool = string_pool(["mipmap"], utf8=True)
    key_pool = string_pool(["ic_launcher", "ic_fg", "ic_bg"], utf8=True)
    n = 3
    # config-change flags per entry: density | version for ic_launcher
    type_spec = struct.pack("<HHIBBHI", 0x0202, 16, 16 + 4 * n, 1, 0, 0, n) + struct.pack("<III", 0x0500, 0, 0)

    def entry(key, val):
        return struct.pack("<HHI", 8, 0, key) + struct.pack("<HBBI", 8, 0, T_STRING, val)

    def type_chunk(density, sdk, entries):
        config = bytearray(64)
        struct.pack_into("<I", config, 0, 64)
        struct.pack_into("<H", config, 14, density)
        struct.pack_into("<H", config, 24, sdk)
        header_size = 8 + 4 + 4 + 4 + 64
        offs, data = [], b""
        for e in entries:
            if e is None:
                offs.append(0xFFFFFFFF)
            else:
                offs.append(len(data)); data += e
        entries_start = header_size + 4 * n
        body = struct.pack("<BBHII", 1, 0, 0, n, entries_start) + bytes(config) + b"".join(struct.pack("<I", o) for o in offs) + data
        return struct.pack("<HHI", 0x0201, header_size, 8 + len(body)) + body

    t_default = type_chunk(0xFFFF, 0, [entry(0, 0), entry(1, 2), entry(2, 3)])   # nodpi
    t_v26 = type_chunk(0xFFFE, 26, [entry(0, 1), None, None])                   # anydpi-v26

    name = PKG.encode("utf-16-le").ljust(256, b"\0")
    pkg_header_size = 8 + 4 + 256 + 4 * 5
    type_strings_off = pkg_header_size
    key_strings_off = pkg_header_size + len(type_pool)
    pkg_body = (struct.pack("<I", 0x7F) + name +
                struct.pack("<IIIII", type_strings_off, 1, key_strings_off, n, 0) +
                type_pool + key_pool + type_spec + t_default + t_v26)
    pkg = struct.pack("<HHI", 0x0200, pkg_header_size, 8 + len(pkg_body)) + pkg_body

    content = global_pool + pkg
    return struct.pack("<HHII", 0x0002, 12, 12 + len(content), 1) + content


# ---------------------------------------------------------------- zip
def write_apk(out, files):
    """files: list of (arcname, bytes, stored)"""
    with zipfile.ZipFile(out, "w") as z:
        for arc, data, stored in files:
            zi = zipfile.ZipInfo(arc, date_time=(2026, 11, 23, 0, 0, 0))
            zi.create_system = 0
            if stored:
                zi.compress_type = zipfile.ZIP_STORED
                offset = z.fp.tell()
                base = offset + 30 + len(arc.encode())
                padlen = (4 - base % 4) % 4
                zi.extra = b"\0" * padlen
            else:
                zi.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(zi, data, compress_type=zi.compress_type, compresslevel=9 if not stored else None)


def main():
    root = os.path.dirname(os.path.abspath(__file__))
    out = sys.argv[1]
    icon_arc = "res/mipmap/ic_launcher.png"
    xml_arc = "res/mipmap-anydpi-v26/ic_launcher.xml"
    fg_arc, bg_arc = "res/mipmap/ic_fg.png", "res/mipmap/ic_bg.png"
    rd = lambda rel: open(os.path.join(root, rel), "rb").read()
    files = [
        ("AndroidManifest.xml", build_manifest(), False),
        ("resources.arsc", build_arsc([icon_arc, xml_arc, fg_arc, bg_arc]), True),
        (icon_arc, rd("res/mipmap/ic_launcher.png"), True),
        (xml_arc, build_adaptive_icon(), False),
        (fg_arc, rd("res/mipmap/ic_fg.png"), True),
        (bg_arc, rd("res/mipmap/ic_bg.png"), True),
    ]
    ddir = os.path.join(root, "dex")
    for fn in sorted(os.listdir(ddir)):
        files.insert(1, (fn, open(os.path.join(ddir, fn), "rb").read(), False))
    # optional native programs (the on-phone model server), unpacked by Android at install
    ldir = os.path.join(root, "lib")
    for dp, _, fns in os.walk(ldir):
        for fn in sorted(fns):
            p = os.path.join(dp, fn)
            files.append(("lib/" + os.path.relpath(p, ldir), open(p, "rb").read(), False))
    adir = os.path.join(root, "assets")
    for dp, _, fns in os.walk(adir):
        for fn in sorted(fns):
            p = os.path.join(dp, fn)
            files.append(("assets/" + os.path.relpath(p, adir), open(p, "rb").read(), False))
    # what the AI pilots read through Class.getResourceAsStream: on Android that is the root of the APK
    jdir = os.path.join(root, "javares")
    if os.path.isdir(jdir):
        for fn in sorted(os.listdir(jdir)):
            files.append((fn, open(os.path.join(jdir, fn), "rb").read(), False))
    write_apk(out, files)
    # verify alignment of stored entries
    with zipfile.ZipFile(out) as z:
        for zi in z.infolist():
            if zi.compress_type == zipfile.ZIP_STORED:
                data_off = zi.header_offset + 30 + len(zi.filename.encode()) + len(zi.extra)
                assert data_off % 4 == 0, zi.filename
    print("wrote", out)


if __name__ == "__main__":
    main()
