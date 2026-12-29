import type { ExpoConfig } from 'expo/config';

// Único lugar donde se cambia el nombre de la app.
const APP_NAME = 'Ddive';

// Identificador de Android. Si cambia después de instalar, Android la trata
// como otra app: hay que desinstalar la anterior y volver a dar los permisos.
const ANDROID_PACKAGE = 'com.darkcode01.ddive';

const config: ExpoConfig = {
  name: APP_NAME,
  slug: 'ddive',
  version: '0.3.1',
  orientation: 'portrait',
  // Claro u oscuro, según el teléfono.
  userInterfaceStyle: 'automatic',
  platforms: ['android'],
  android: {
    package: ANDROID_PACKAGE,
    // Nada de la app (incluida la llave, más adelante) va a las copias de Google.
    allowBackup: false,
  },
  // Android 11 o más nuevo: es lo mínimo que piden las acciones que usa el agente.
  plugins: [['expo-build-properties', { android: { minSdkVersion: 30 } }]],
};

export default config;
