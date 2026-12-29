import { useEffect, useState } from 'react';
import { AppState } from 'react-native';

import PhoneAgent from '../modules/phone-agent';
import { messageOf } from './ui';

const HOUR = 60 * 60 * 1000;

export type Updates = {
  /** La versión nueva, o null si no hay. */
  next: string | null;
  installing: boolean;
  checking: boolean;
  error: string | null;
  check: () => Promise<void>;
  install: () => Promise<void>;
};

/** Busca una versión nueva al abrir la app, y después como mucho una vez por hora. */
export function useUpdates(): Updates {
  const [next, setNext] = useState<string | null>(null);
  const [checking, setChecking] = useState(false);
  const [installing, setInstalling] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function check() {
    setChecking(true);
    setError(null);
    try {
      setNext(await PhoneAgent.checkUpdate());
    } catch (caught) {
      setError(messageOf(caught));
    } finally {
      setChecking(false);
    }
  }

  async function install() {
    setInstalling(true);
    setError(null);
    try {
      await PhoneAgent.installUpdate();
    } catch (caught) {
      setError(messageOf(caught));
    } finally {
      setInstalling(false);
    }
  }

  useEffect(() => {
    let last = 0;
    const quietly = () => {
      if (Date.now() - last < HOUR) return;
      last = Date.now();
      // Sin internet no hace falta avisar: se vuelve a buscar más tarde.
      PhoneAgent.checkUpdate().then(setNext, () => {
        last = 0;
      });
    };
    quietly();
    const subscription = AppState.addEventListener('change', (state) => {
      if (state === 'active') quietly();
    });
    return () => subscription.remove();
  }, []);

  return { next, checking, installing, error, check, install };
}
