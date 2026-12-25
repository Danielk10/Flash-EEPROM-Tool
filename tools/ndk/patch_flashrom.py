import os
import re

meson_path = "meson.build"
if not os.path.exists(meson_path):
    print("Error: meson.build no encontrado.")
    raise SystemExit(1)

with open(meson_path, "r", encoding="utf-8") as f:
    content = f.read()

# 1. Sistemas serie en Android
content = re.sub(
    r"(systems_serial\s*=\s*\[)([^\]]+)(\])",
    lambda m: m.group(1) + m.group(2) + (", 'android'" if "'android'" not in m.group(2) else "") + m.group(3),
    content
)

# 2. Acceso a hardware y PCI en Android
content = re.sub(
    r"(systems_hwaccess\s*=\s*\[)([^\]]+)(\])",
    lambda m: m.group(1) + m.group(2) + (", 'android'" if "'android'" not in m.group(2) else "") + m.group(3),
    content
)

# 3. custom_baud_linux y familias de CPU para Android
content = re.sub(
    r"host_machine\.system\(\)\s*==\s*'linux'",
    "host_machine.system() in ['linux', 'android']",
    content
)

# 4. Controladores exclusivos de Linux (linux_spi, linux_mtd, i2c, etc.)
content = re.sub(
    r"('systems'\s*:\s*\[\s*'linux'\s*\])",
    r"'systems' : [ 'linux', 'android' ]",
    content
)

with open(meson_path, "w", encoding="utf-8") as f:
    f.write(content)

print("[PATCH] meson.build preparado para Android.")

# 5. Helper I2C: Meson detecta Termux como "android", pero platform/meson.build
#    solo habilitaba i2c_linux.c para "linux". Sin este cambio quedan fuera
#    mediatek_i2c_spi, mstarddc_spi, realtek_mst_i2c_spi y parade_lspcon.
platform_path = os.path.join("platform", "meson.build")
if not os.path.exists(platform_path):
    print("Error: platform/meson.build no encontrado.")
    raise SystemExit(1)

with open(platform_path, "r", encoding="utf-8") as f:
    platform = f.read()

platform, count = re.subn(
    r"target_machine\.system\(\)\s*==\s*'linux'",
    "target_machine.system() in ['linux', 'android']",
    platform,
)
if count == 0:
    print("Error: no se encontró la comprobación I2C en platform/meson.build.")
    raise SystemExit(1)

with open(platform_path, "w", encoding="utf-8") as f:
    f.write(platform)

print(f"[PATCH] platform/meson.build: helper I2C habilitado para Android ({count} cambio).")
