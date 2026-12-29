import { useEffect, useState } from 'react';
import { AppState } from 'react-native';

import PhoneAgent from '../modules/phone-agent';
import { Body, Button, Card } from './ui';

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

export function ServiceCard({ appName }: { appName: string }) {
  return (
    <Card title="Falta un permiso">
      <Body>
        Activa {appName} en Ajustes &gt; Accesibilidad. Con eso puede leer la pantalla y tocar en las apps que marques.
      </Body>
      <Body quiet>
        Si Android no te deja, abre la información de la app, toca el menú de tres puntos y elige «Permitir ajustes
        restringidos».
      </Body>
      <Button title="Abrir Accesibilidad" onPress={() => PhoneAgent.openAccessibilitySettings()} />
    </Card>
  );
}
