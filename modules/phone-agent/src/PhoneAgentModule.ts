import { NativeModule, requireNativeModule } from 'expo';

export type PhoneInfo = {
  appName: string;
  manufacturer: string;
  model: string;
  androidVersion: string;
  apiLevel: number;
};

export type InstalledApp = {
  packageName: string;
  label: string;
  /** Bancos, claves, ajustes y permisos: no se pueden marcar. */
  forbidden: boolean;
};

/** Una acción escrita a mano, para la pantalla de depuración. */
export type ActionRequest =
  | { tool: 'tap'; id: number }
  | { tool: 'type'; id: number; text: string }
  | { tool: 'scroll'; id?: number; direction: 'up' | 'down' }
  | { tool: 'press_enter' | 'back' | 'home' };

/** Lo que TypeScript puede pedirle a Kotlin. Cada función existe con el mismo nombre en PhoneAgentModule.kt. */
declare class PhoneAgentModule extends NativeModule {
  getPhoneInfo(): PhoneInfo;
  /** true si activaste la app en Ajustes > Accesibilidad. */
  isServiceOn(): boolean;
  openAccessibilitySettings(): void;
  /** Espera unos segundos, para que cambies de app, y devuelve lo que se ve en forma de lista. */
  readScreen(delaySeconds: number): Promise<string>;
  /** Las apps con ícono, sin contar esta. */
  listApps(): Promise<InstalledApp[]>;
  /** Los paquetes de las apps que el agente puede leer y tocar. */
  getAllowedApps(): string[];
  setAllowedApps(packages: string[]): void;
  /** Espera, lee la pantalla y hace una acción. `request` es un ActionRequest en JSON. */
  tryAction(request: string, delaySeconds: number): Promise<string>;
}

export default requireNativeModule<PhoneAgentModule>('PhoneAgent');
