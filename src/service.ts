import { useEffect, useState } from 'react';
import { AppState } from 'react-native';

import PhoneAgent from '../modules/phone-agent';

/** Dice si el servicio está activo. Se revisa al volver a la app, porque se activa en los ajustes de Android. */
export function useServiceOn(): boolean {
  const [on, setOn] = useState(() => PhoneAgent.isServiceOn());
  useEffect(() => {
    const refresh = () => setOn(PhoneAgent.isServiceOn());
    const subscription = AppState.addEventListener('change', refresh);
    const timer = setInterval(refresh, 1500);
    return () => {
      subscription.remove();
      clearInterval(timer);
    };
  }, []);
  return on;
}
