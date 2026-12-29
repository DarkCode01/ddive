import { useSyncExternalStore } from 'react';

import PhoneAgent from '../modules/phone-agent';

// Los ajustes viven en Kotlin. Esto avisa a las pantallas cuando uno cambia.
const listeners = new Set<() => void>();

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function notify() {
  listeners.forEach((listener) => listener());
}

/** Como useState, pero se guarda en el teléfono y lo ven todas las pantallas. */
export function useStored<T>(name: string, initial: T): [T, (value: T) => void] {
  const json = useSyncExternalStore(subscribe, () => PhoneAgent.getItem(name));
  const save = (value: T) => {
    PhoneAgent.setItem(name, JSON.stringify(value));
    notify();
  };
  return [json === null ? initial : (JSON.parse(json) as T), save];
}

// useSyncExternalStore compara por referencia: con el texto unido, solo cambia si cambió la lista.
const allowedApps = () => PhoneAgent.getAllowedApps().join('\n');

/** Los paquetes de las apps que Ddive puede usar. */
export function useAllowedApps(): [string[], (packages: string[]) => void] {
  const joined = useSyncExternalStore(subscribe, allowedApps);
  const save = (packages: string[]) => {
    PhoneAgent.setAllowedApps(packages);
    notify();
  };
  return [joined === '' ? [] : joined.split('\n'), save];
}

/** Si hay una llave guardada. La llave en sí no se puede leer desde TypeScript. */
export function useHasKey(): boolean {
  return useSyncExternalStore(subscribe, () => PhoneAgent.hasKey());
}

export function saveKey(key: string) {
  PhoneAgent.saveKey(key);
  notify();
}

export function clearKey() {
  PhoneAgent.clearKey();
  notify();
}
