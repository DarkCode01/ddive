import { NativeModule, requireNativeModule } from 'expo';

export type PhoneInfo = {
  appName: string;
  manufacturer: string;
  model: string;
  androidVersion: string;
  apiLevel: number;
};

/** Lo que TypeScript puede pedirle a Kotlin. Cada función existe con el mismo nombre en PhoneAgentModule.kt. */
declare class PhoneAgentModule extends NativeModule {
  getPhoneInfo(): PhoneInfo;
  /** true si activaste la app en Ajustes > Accesibilidad. */
  isServiceOn(): boolean;
  openAccessibilitySettings(): void;
  /** Espera unos segundos, para que cambies de app, y devuelve lo que se ve en forma de lista. */
  readScreen(delaySeconds: number): Promise<string>;
}

export default requireNativeModule<PhoneAgentModule>('PhoneAgent');
