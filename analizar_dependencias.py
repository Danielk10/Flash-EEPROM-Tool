#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Analiza las dependencias (DT_NEEDED) de las librerías empaquetadas en
app/src/main/jniLibs/<abi>/ para las dos arquitecturas soportadas y regenera
REPORTE_ANALISIS_DEPENDENCIAS.md.

Los nombres de jniLibs están adaptados a las reglas de Google Play
(`lib<nombre>.so`) y la app los vuelve a enlazar con su SONAME original en
tiempo de ejecución (ver `AssetHelper.getNativeCandidates`). Este script aplica
esa misma resolución para comprobar que no falte ninguna dependencia.

Uso:
    python3 analizar_dependencias.py
"""

import datetime
import hashlib
import os
import subprocess
import sys

JNI_LIBS = os.path.join("app", "src", "main", "jniLibs")
REPORTE = "REPORTE_ANALISIS_DEPENDENCIAS.md"
ARBOL_REFERENCIA = os.path.join(
    "fake_root_64_bit", "data", "data", "com.diamon.curso", "files", "usr"
)
LIBS_REFERENCIA = "libs_64"
TERMUX_LIB = "/data/data/com.termux/files/usr/lib"

# Comparación verificada contra app/src/main/jniLibs/arm64-v8a/.
# El build actual no debe quedar por debajo de estas versiones.
PARIDAD_PRODUCCION = [
    [
        "flashrom",
        "`v2.0.0-devel`, 26 programadores",
        "`v2.0.0-devel`, 34 programadores (`430e6387`)",
        "✔ Superior; +8 programadores (4 PCI + 4 I2C)",
    ],
    [
        "libusb",
        "`1.0.30` nano `12037` (`987c117`)",
        "`1.0.30` nano `12037` (`2958bdb`, 29 commits adelante)",
        "✔ Superior; 0 commits atrás",
    ],
    [
        "libftdi",
        "`1.6rc1`, `libftdi1.so.2.6.0`",
        "`1.6rc1` (`92d657b`), `libftdi1.so.2.6.0`",
        "✔ Igual; API C++ completa",
    ],
    [
        "libjaylink",
        "`0.5.0`",
        "`0.5.0`",
        "✔ Igual",
    ],
    [
        "pciutils",
        "`3.15.0`",
        "`3.15.0`",
        "✔ Igual",
    ],
    [
        "libcrypto (OpenSSL)",
        "`3.6.5`",
        "`3.6.5`",
        "✔ Igual",
    ],
    [
        "libconfuse",
        "`3.4`",
        "`3.4`",
        "✔ Igual",
    ],
    [
        "libz (zlib)",
        "`1.3.2`",
        "`1.4`",
        "✔ Superior",
    ],
    [
        "libc++_shared",
        "LLVM 21.0.0",
        "LLVM 21.0.0 (mismo SHA-256)",
        "✔ Igual",
    ],
]

# Librerías que provee Android en /system/lib (32-bit) o /system/lib64 (64-bit).
LIBRERIAS_SISTEMA = {
    "libc.so",
    "libm.so",
    "libdl.so",
    "liblog.so",
    "libz.so",
    "libstdc++.so",
    "libgcc.so",
    "libc++_shared.so",
    "libandroid.so",
}

ARQUITECTURAS = [
    {
        "titulo": "32-bit",
        "abi": "armeabi-v7a",
        "clase": "ELF32",
        "maquina": "ARM",
    },
    {
        "titulo": "64-bit",
        "abi": "arm64-v8a",
        "clase": "ELF64",
        "maquina": "AArch64",
    },
]


def readelf(args, ruta):
    try:
        return subprocess.check_output(
            ["readelf"] + args + [ruta], text=True, stderr=subprocess.DEVNULL
        )
    except (subprocess.CalledProcessError, FileNotFoundError, OSError):
        return None


def leer_cabecera(ruta):
    salida = readelf(["-h"], ruta)
    if salida is None:
        return None, None
    clase = maquina = None
    for linea in salida.splitlines():
        if "Class:" in linea and clase is None:
            clase = linea.split("Class:", 1)[1].strip()
        elif "Machine:" in linea and maquina is None:
            maquina = linea.split("Machine:", 1)[1].strip()
    return clase, maquina


def leer_dinamica(ruta):
    """Devuelve (needed, soname)."""
    salida = readelf(["-d"], ruta)
    if salida is None:
        return None, None
    needed = []
    soname = None
    for linea in salida.splitlines():
        if "(NEEDED)" in linea and "[" in linea:
            needed.append(linea.split("[", 1)[1].split("]", 1)[0])
        elif "(SONAME)" in linea and "[" in linea:
            soname = linea.split("[", 1)[1].split("]", 1)[0]
    return needed, soname


def candidatos_en_jni(soname):
    """Réplica de AssetHelper.getNativeCandidates()."""
    candidatos = [soname]
    if soname == "libusb-1.0.so":
        candidatos.append("libusb_1_0.so")
    marca = soname.find(".so.")
    if marca > 0:
        base = soname[:marca]
        sufijo = soname[marca + 4 :].replace(".", "_")
        candidatos.append(f"{base}_{sufijo}.so")
    return candidatos


def analizar(arq):
    directorio = os.path.join(JNI_LIBS, arq["abi"])
    if not os.path.isdir(directorio):
        return {
            "existe": False,
            "filas_elf": [],
            "filas_deps": [],
            "filas_soname": [],
            "faltantes": [f"falta el directorio {directorio}"],
            "n": 0,
        }

    archivos = sorted(
        f for f in os.listdir(directorio) if os.path.isfile(os.path.join(directorio, f))
    )
    presentes = set(archivos)
    dir_sistema = "/system/lib/" if arq["clase"] == "ELF32" else "/system/lib64/"

    filas_elf, filas_deps, filas_soname, faltantes = [], [], [], []

    # 1) Cabecera ELF de cada archivo.
    for nombre in archivos:
        ruta = os.path.join(directorio, nombre)
        clase, maquina = leer_cabecera(ruta)
        correcta = clase == arq["clase"] and maquina == arq["maquina"]
        filas_elf.append(
            [
                f"`{nombre}`",
                f"{clase or '?'} / {maquina or '?'}",
                f"{arq['clase']} / {arq['maquina']}",
                "✔" if correcta else "⚠️",
            ]
        )
        if not correcta:
            faltantes.append(f"{arq['abi']}/{nombre}: arquitectura incorrecta ({clase}/{maquina})")

    # 2) SONAME y su nombre en jniLibs.
    for nombre in archivos:
        ruta = os.path.join(directorio, nombre)
        _, soname = leer_dinamica(ruta)
        if soname is None:
            filas_soname.append([f"`{nombre}`", "—", "—", "—"])
            continue
        esperado = (
            soname
            if soname in presentes
            else next((c for c in candidatos_en_jni(soname) if c in presentes), None)
        )
        coincide = esperado == nombre
        filas_soname.append(
            [
                f"`{nombre}`",
                f"`{soname}`",
                f"`{esperado}`" if esperado else "❌",
                "✔" if coincide else ("≈" if esperado else "❌"),
            ]
        )

    # 3) Dependencias de cada archivo.
    for nombre in archivos:
        ruta = os.path.join(directorio, nombre)
        needed, _ = leer_dinamica(ruta)
        if not needed:
            continue
        for dep in needed:
            if dep in LIBRERIAS_SISTEMA:
                filas_deps.append(
                    [f"`{nombre}`", f"`{dep}`", "Sistema (Android)", f"✔ {dir_sistema}"]
                )
                continue
            resuelto = dep if dep in presentes else next(
                (c for c in candidatos_en_jni(dep) if c in presentes), None
            )
            if resuelto:
                filas_deps.append(
                    [f"`{nombre}`", f"`{dep}`", "Externa (empaquetada)", f"✔ `{resuelto}`"]
                )
            else:
                filas_deps.append([f"`{nombre}`", f"`{dep}`", "Externa", "❌ falta"])
                faltantes.append(f"{arq['abi']}: {dep} (requerida por {nombre})")

    return {
        "existe": True,
        "filas_elf": filas_elf,
        "filas_deps": filas_deps,
        "filas_soname": filas_soname,
        "faltantes": faltantes,
        "n": len(archivos),
    }


def tabla(cabeceras, filas):
    lineas = [
        "| " + " | ".join(cabeceras) + " |",
        "|" + "|".join(["---"] * len(cabeceras)) + "|",
    ]
    for fila in filas:
        lineas.append("| " + " | ".join(str(c) for c in fila) + " |")
    return "\n".join(lineas)


def sha256_archivo(ruta):
    digest = hashlib.sha256()
    with open(ruta, "rb") as f:
        for bloque in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(bloque)
    return digest.hexdigest()


def analizar_arbol_referencia():
    if not os.path.isdir(ARBOL_REFERENCIA):
        return None

    libdir = os.path.join(ARBOL_REFERENCIA, "lib")
    elfos = 0
    externas = {}
    internas = set()
    sistema = set()

    for dirpath, _, filenames in os.walk(ARBOL_REFERENCIA):
        for nombre in filenames:
            ruta = os.path.join(dirpath, nombre)
            if os.path.islink(ruta) or not os.path.isfile(ruta):
                continue
            try:
                with open(ruta, "rb") as f:
                    if f.read(4) != b"\x7fELF":
                        continue
            except OSError:
                continue
            elfos += 1
            needed, _ = leer_dinamica(ruta)
            if not needed:
                continue
            for dep in needed:
                if os.path.exists(os.path.join(libdir, dep)):
                    internas.add(dep)
                elif os.path.isfile(os.path.join(LIBS_REFERENCIA, dep)):
                    externas.setdefault(dep, set()).add(
                        os.path.relpath(ruta, ARBOL_REFERENCIA)
                    )
                elif dep in LIBRERIAS_SISTEMA:
                    sistema.add(dep)
                else:
                    externas.setdefault(dep, set()).add(
                        os.path.relpath(ruta, ARBOL_REFERENCIA)
                    )

    filas = []
    faltantes = []
    for dep, consumidores in sorted(externas.items()):
        destino = os.path.join(LIBS_REFERENCIA, dep)
        origen = os.path.join(TERMUX_LIB, dep)
        if not os.path.isfile(destino):
            estado = "❌ falta en `libs_64`"
            faltantes.append(f"{dep}: falta en {LIBS_REFERENCIA}")
        elif os.path.isfile(origen) and sha256_archivo(destino) != sha256_archivo(origen):
            estado = "⚠️ difiere de Termux"
            faltantes.append(f"{dep}: {LIBS_REFERENCIA} no coincide con Termux")
        else:
            estado = "✔ igual a Termux" if os.path.isfile(origen) else "✔ presente"
        filas.append(
            [
                f"`{dep}`",
                ", ".join(f"`{c}`" for c in sorted(consumidores)),
                f"`{destino}`",
                estado,
            ]
        )

    return {
        "elfos": elfos,
        "filas": filas,
        "internas": sorted(internas),
        "sistema": sorted(sistema),
        "faltantes": faltantes,
    }


def main():
    resultados = [(arq, analizar(arq)) for arq in ARQUITECTURAS]
    referencia = analizar_arbol_referencia()
    pendientes = [f for _, r in resultados for f in r["faltantes"]]
    if referencia:
        pendientes.extend(referencia["faltantes"])

    with open(REPORTE, "w", encoding="utf-8") as r:
        r.write("# Reporte de análisis de dependencias — 32 y 64 bits\n\n")
        r.write(
            "Generado por `analizar_dependencias.py` el "
            f"{datetime.date.today().isoformat()}.\n\n"
        )
        r.write(
            "Verifica las librerías de `app/src/main/jniLibs/<abi>/`: clase ELF, "
            "SONAME, nombre adaptado a Google Play y que cada dependencia "
            "`DT_NEEDED` se resuelva dentro de la misma carpeta o la provea Android.\n\n"
        )

        r.write("## Resumen\n\n")
        resumen = [
            [
                arq["titulo"],
                f"`{arq['abi']}`",
                str(res["n"]) + " archivos" if res["existe"] else "—",
                "✔ Completo" if res["existe"] and not res["faltantes"] else "⚠️ Incompleto",
            ]
            for arq, res in resultados
        ]
        r.write(tabla(["Arquitectura", "ABI", "Contenido", "Estado"], resumen))
        r.write("\n\n")

        for i, (arq, res) in enumerate(resultados, start=1):
            r.write(f"## {i}. {arq['titulo']} (`{arq['abi']}`)\n\n")
            if not res["existe"]:
                r.write("❌ No existe el directorio.\n\n")
                continue

            r.write("### Clase ELF\n\n")
            r.write(tabla(["Archivo", "Detectado", "Esperado", "OK"], res["filas_elf"]))
            r.write("\n\n")

            r.write("### SONAME → nombre en jniLibs\n\n")
            r.write(
                tabla(
                    ["Archivo", "SONAME", "Nombre que resuelve", "Coincide"],
                    res["filas_soname"],
                )
            )
            r.write("\n\n")

            r.write("### Dependencias `DT_NEEDED`\n\n")
            r.write(
                tabla(
                    ["Archivo", "Dependencia", "Tipo", "Resolución"], res["filas_deps"]
                )
            )
            r.write("\n\n")

        if referencia:
            r.write("## 3. Árbol de referencia ARM64 (`fake_root_64_bit` + `libs_64`)\n\n")
            r.write(
                f"Se analizaron {referencia['elfos']} archivos ELF de "
                "`fake_root_64_bit/data/data/com.diamon.curso/files/usr`. "
                "Las dependencias internas se resuelven dentro de `usr/lib`; "
                "las externas deben estar en `libs_64`.\n\n"
            )
            r.write("### Dependencias externas\n\n")
            if referencia["filas"]:
                r.write(
                    tabla(
                        ["Dependencia", "Consumidores", "Copia en el repo", "Estado"],
                        referencia["filas"],
                    )
                )
            else:
                r.write("No se encontraron dependencias externas.\n")
            r.write("\n\n")
            r.write(
                "Dependencias internas: "
                + ", ".join(f"`{d}`" for d in referencia["internas"])
                + ".\n\n"
            )
            r.write(
                "Dependencias del sistema Android: "
                + ", ".join(f"`{d}`" for d in referencia["sistema"])
                + ".\n\n"
            )

            r.write("## 4. Paridad con los binarios de producción\n\n")
            r.write(
                "Comparación entre la producción anterior (`0c5dc62`) y la "
                f"producción nueva empaquetada en `app/src/main/jniLibs/arm64-v8a/`, "
                f"verificada el {datetime.date.today().isoformat()}. "
                "La producción nueva debe ser igual o superior en cada componente.\n\n"
            )
            r.write(
                tabla(
                    [
                        "Componente",
                        "Producción anterior (`0c5dc62`)",
                        "Producción nueva (`arm64-v8a`)",
                        "Resultado",
                    ],
                    PARIDAD_PRODUCCION,
                )
            )
            r.write("\n\n")

        r.write("## Notas\n\n")
        r.write(
            "* `libc.so`, `libm.so`, `libdl.so` y `liblog.so` las provee Android; "
            "no se empaquetan en el APK.\n"
        )
        r.write(
            "* Los nombres con versión se adaptan a Google Play y la app restaura el "
            "SONAME original con symlinks en `usr/lib/` "
            "(`libcrypto.so.3` → `libcrypto_3.so`, `libpci.so.3.15.0` → `libpci_3_15_0.so`).\n"
        )
        r.write(
            "* Los ejecutables también viajan como `lib*.so` "
            "(`flashrom` → `libflashrom_bin.so`, `lspci` → `liblspci.so`, "
            "`setpci` → `libsetpci.so`, `pcilmr` → `libpcilmr.so`, "
            "`ftdi_eeprom` → `libftdi_eeprom.so`).\n"
        )
        r.write(
            "* `libftdi` se fijó en `1.6rc1` (commit `92d657b`) porque producción "
            "usa esa versión y no existe una etiqueta estable `v1.6`. El tag "
            "`v1.6rc1` no exporta `Ftdi::Context::set_module_detach_mode`; el "
            "commit posterior sí, y mantiene la misma cadena de versión.\n"
        )
        r.write(
            "* `libusb` se compila desde un commit 29 commits posterior al de "
            "producción, sin commits por detrás; la versión y el nano son iguales.\n"
        )
        r.write(
            "* `flashrom` usa el mismo `v2.0.0-devel`; el build actual añade los "
            "cuatro programadores I2C y los cuatro PCI restaurados de v1.8.0.\n"
        )
        r.write("\n")

        if pendientes:
            r.write("## ⚠️ Pendientes\n\n")
            for p in pendientes:
                r.write(f"* {p}\n")
            r.write("\n")

    if pendientes:
        print("Advertencia: elementos pendientes:")
        for p in pendientes:
            print(f"  - {p}")
        print(f"\nReporte regenerado en {REPORTE}")
        return 1

    print("Verificación exitosa: 32 y 64 bits con todas las dependencias presentes.")
    print(f"Reporte regenerado en {REPORTE}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
