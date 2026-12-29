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

/** Lo que hace falta para empezar una tarea. */
export type TaskRequest = {
  task: string;
  model: string;
  /** Si el modelo acepta el ajuste de razonamiento. */
  reasoning: boolean;
  /** Permite mandar capturas. Hace falta que el modelo acepte imágenes. */
  look: boolean;
  /** Dice el resultado en voz alta. */
  speak: boolean;
};

export type Outcome = {
  status: 'done' | 'failed' | 'stopped';
  message: string;
  steps: number;
  costUsd: number;
  seconds: number;
};

/** La tarea en curso, o la última. `outcome` aparece al terminar. */
export type Run = {
  id: number;
  task: string;
  model: string;
  running: boolean;
  lines: string[];
  outcome?: Outcome;
};

type Events = {
  /** `run` es un Run en JSON. */
  onRun(event: { run: string }): void;
};

/** Lo que TypeScript puede pedirle a Kotlin. Cada función existe con el mismo nombre en PhoneAgentModule.kt. */
declare class PhoneAgentModule extends NativeModule<Events> {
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
  /** Un almacén pequeño para los ajustes de la app. */
  getItem(name: string): string | null;
  setItem(name: string, value: string): void;
  /** La llave de OpenRouter se guarda cifrada y no se puede volver a leer desde aquí. */
  hasKey(): boolean;
  saveKey(key: string): void;
  clearKey(): void;
  /** Dólares que quedan del tope de la llave, o null si no tiene tope. Falla si la llave no sirve. */
  checkKey(): Promise<number | null>;
  /** Empieza una tarea. Falla si falta la llave, el permiso, o si ya hay otra en curso. `request` es un TaskRequest en JSON. */
  startTask(request: string): void;
  stopTask(): void;
  /** Un Run en JSON, o null si no se ha corrido nada. */
  getRun(): string | null;
  /** Escucha una frase y la devuelve. Necesita el permiso del micrófono. */
  listen(): Promise<string>;
  /** Espera, lee la pantalla y hace una acción. `request` es un ActionRequest en JSON. */
  tryAction(request: string, delaySeconds: number): Promise<string>;
}

export default requireNativeModule<PhoneAgentModule>('PhoneAgent');
