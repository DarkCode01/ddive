#!/usr/bin/env bash
# Crea la llave que firma las versiones de Ddive y la guarda como secreto en tu repo de GitHub.
# Se corre una sola vez, en tu computadora. La llave queda en ~/.ddive, fuera del repo.
set -euo pipefail

REPO="DarkCode01/ddive"
DIR="$HOME/.ddive"
KEY="$DIR/ddive.p12"
PASS="$DIR/clave.txt"

command -v keytool >/dev/null || { echo "Falta keytool. Viene con Java y con Android Studio."; exit 1; }

if [ -e "$KEY" ]; then
  echo "Ya hay una llave en $DIR. Uso esa."
else
  mkdir -p "$DIR" && chmod 700 "$DIR"
  (umask 077 && openssl rand -hex 24 > "$PASS")
  keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -alias ddive -keyalg RSA -keysize 4096 \
    -validity 10950 -dname "CN=Ddive" -storepass:file "$PASS"
  chmod 600 "$KEY"
fi

if command -v gh >/dev/null && gh auth status >/dev/null 2>&1; then
  base64 < "$KEY" | tr -d '\n' | gh secret set DDIVE_KEYSTORE --repo "$REPO"
  tr -d '\n' < "$PASS" | gh secret set DDIVE_KEYSTORE_PASSWORD --repo "$REPO"
  gh workflow run apk.yml --repo "$REPO"
  echo "Listo. GitHub está publicando la primera versión firmada."
else
  base64 < "$KEY" | tr -d '\n' > "$DIR/ddive.p12.txt" && chmod 600 "$DIR/ddive.p12.txt"
  echo "No encontré gh con tu sesión abierta. En GitHub, abre $REPO > Settings > Secrets and variables > Actions"
  echo "y crea estos dos secretos con el contenido de cada archivo:"
  echo "  DDIVE_KEYSTORE           $DIR/ddive.p12.txt"
  echo "  DDIVE_KEYSTORE_PASSWORD  $PASS"
  echo "Después, en Actions > APK, toca Run workflow."
fi
echo "Guarda una copia de $DIR en un lugar seguro. Si la pierdes, habrá que desinstalar la app para volver a actualizarla."
