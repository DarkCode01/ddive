"""Recorre las pantallas de Ddive en el emulador que esté abierto y las guarda en pantallas/.

Lo llama .github/workflows/pantallas.yml con el APK que incluye el escaparate (Showcase.kt).
Cada foto sale también en el registro, en base64, para poder verla sin bajar nada.
"""

import base64
import io
import json
import pathlib
import subprocess
import sys
import time

from PIL import Image

APP = "com.darkcode01.ddive"
SERVICE = f"{APP}/expo.modules.phoneagent.AgentService"
OUT = pathlib.Path("pantallas")
# Para mirar solo algunas mientras se arregla algo.
ONLY = sys.argv[2:]


def adb(*args: str) -> str:
    try:
        return subprocess.run(["adb", *args], capture_output=True, text=True, check=False, timeout=90).stdout
    except subprocess.TimeoutExpired:
        print("adb no respondió:", *args, flush=True)
        return ""


def shell(command: str) -> str:
    return adb("shell", command)


def do(what: str, value: str = "", **extra: str) -> None:
    parts = [f"--es do {what}", f"--es value {quoted(value)}"] if value else [f"--es do {what}"]
    parts += [f"--es {key} {quoted(text)}" for key, text in extra.items()]
    shell(f"am broadcast -n {APP}/expo.modules.phoneagent.Showcase {' '.join(parts)}")


def quoted(text: str) -> str:
    return "'" + text.replace("'", "'\\''") + "'"


def photo(name: str, wait: float = 1.2) -> None:
    time.sleep(wait)
    raw = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, check=True, timeout=60).stdout
    image = Image.open(io.BytesIO(raw)).convert("RGB")
    OUT.mkdir(exist_ok=True)
    image.save(OUT / f"{name}.png")
    small = io.BytesIO()
    image.resize((390, round(390 * image.height / image.width))).save(small, "WEBP", quality=70)
    text = base64.b64encode(small.getvalue()).decode()
    for index in range(0, len(text), 2000):
        print(f"FOTO {name} {text[index:index + 2000]}")
    sys.stdout.flush()


def restart() -> None:
    """Cerrar la app a la fuerza le quita el permiso, y Android tarda un momento en hacerlo."""
    shell(f"am force-stop {APP}")
    time.sleep(2)
    service(on=False)
    service(on=True)


def app() -> None:
    restart()
    shell(f"monkey -p {APP} -c android.intent.category.LAUNCHER 1")
    time.sleep(5)


def chat() -> None:
    shell(f"am start -f 0x10008000 -n {APP}/expo.modules.phoneagent.FakeChat")
    time.sleep(1.5)


def touch(x: float, y: float) -> None:
    """Un toque de verdad, en las medidas de los dibujos: 390 por 844."""
    shell(f"input tap {round(x * 3)} {round(y * 3)}")
    time.sleep(0.8)


def service(on: bool) -> None:
    if on:
        shell(f"settings put secure enabled_accessibility_services {SERVICE}")
    else:
        shell("settings delete secure enabled_accessibility_services")
    shell(f"settings put secure accessibility_enabled {int(on)}")
    time.sleep(2)


def screens(mode: str) -> None:
    """Las de la app."""
    do("set", json.dumps(mode), name="ui.theme")
    app()
    photo(f"{mode}-inicio")
    for label, name in [("Ajustes", "ajustes"), ("Modelo", "modelo"), ("Voz", "voz"), ("Elegir apps", "apps")]:
        do("tap", label)
        photo(f"{mode}-{name}")
        if name != "ajustes":
            shell("input keyevent BACK")
            time.sleep(0.8)
    app()
    do("tap", "o escríbelo aquí")
    photo(f"{mode}-escribir", wait=2.5)


def overlays(mode: str) -> None:
    """Las de encima de otras apps."""
    do("set", json.dumps(mode), name="ui.theme")
    shell(f"cmd uimode night {'yes' if mode == 'dark' else 'no'}")
    chat()
    do("set", "true", name="ui.button")
    do("button")
    photo(f"{mode}-boton")
    do("tap", "Dar una tarea a Ddive")
    photo(f"{mode}-hablar")
    touch(195, 726)  # o escríbelo aquí
    photo(f"{mode}-escribir-encima", wait=2.5)
    shell("input keyevent BACK")  # Cierra el teclado.
    time.sleep(1)
    shell("input keyevent BACK")
    time.sleep(1)
    chat()
    touch(100, 798)  # El campo del chat: abre el teclado.
    photo(f"{mode}-boton-teclado", wait=2)
    shell("input keyevent BACK")
    time.sleep(1)
    do("set", "false", name="ui.button")
    do("button")

    do("bar", "Escribo el mensaje")
    do("read")
    photo(f"{mode}-barra")
    touch(100, 798)  # El campo del chat: abre el teclado.
    do("read")
    photo(f"{mode}-barra-teclado", wait=2)
    shell("input keyevent BACK")
    time.sleep(1)
    do("steer")
    photo(f"{mode}-corregir")
    touch(195, 784)  # Seguir igual
    do("review")
    photo(f"{mode}-mensaje", wait=1.0)
    time.sleep(5)
    do("confirm", 'Tocar "Eliminar"')
    photo(f"{mode}-borrar")
    touch(112, 750)  # No, déjalo
    do("permission", 'Tocar "Compartir"')
    photo(f"{mode}-permiso")
    touch(195, 750)  # No
    do("end")
    do("good", "Le escribí a Ana que llegas en 10 minutos.")
    photo(f"{mode}-listo")
    do("bad", "No encontré a Ana en tus chats.")
    photo(f"{mode}-fallo")
    do("end")


def task() -> None:
    """Una tarea entera. El registro dice cuántas veces la barra tapó algo y cuántos mensajes salieron."""
    restart()
    for name in ("tarea", "tarea-teclado"):
        chat()
        if name == "tarea-teclado":
            touch(100, 798)
            time.sleep(1)
        do("task")
        for index in range(9):
            photo(f"{name}-{index}", wait=0.9)
        time.sleep(6)


def main() -> None:
    print(adb("install", "-r", "-g", sys.argv[1]), flush=True)
    # Un teléfono de 390 por 844, como el de los dibujos.
    shell("wm size 1170x2532")
    shell("wm density 480")
    shell("settings put secure show_ime_with_hard_keyboard 1")
    time.sleep(3)

    parts = {
        "configurar": setup,
        "claro": lambda: (screens("light"), overlays("light")),
        "oscuro": lambda: (screens("dark"), overlays("dark")),
        "tarea": task,
    }
    try:
        for name, part in parts.items():
            if not ONLY or name in ONLY:
                part()
    finally:
        print(adb("logcat", "-d", "-s", "Escaparate:*", "AndroidRuntime:E", "ReactNativeJS:*"))


def setup() -> None:
    """Los tres pasos del principio, y deja la app lista."""
    shell(f"monkey -p {APP} -c android.intent.category.LAUNCHER 1")
    photo("paso-1", wait=9)
    service(on=True)
    photo("paso-2", wait=4)
    # No es una llave de verdad: solo hace falta que haya algo guardado.
    do("key", "llave-de-mentira")
    app()
    photo("paso-3", wait=3)
    do("set", "com.google.android.deskclock", name="allowed_packages")
    do("set", json.dumps(["Dile a Ana que llego en 10 minutos", "Borra la lista del súper", "Pon una alarma a las 7"]), name="ui.recent")


main()
