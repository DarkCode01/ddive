import { useEffect, useState } from 'react';

import PhoneAgent from '../../modules/phone-agent';
import type { PageProps } from '../App';
import { useRun } from '../runs';
import { useServiceOn } from '../service';
import { useAllowedApps, useHasKey } from '../storage';
import { HomeScreen } from './HomeScreen';
import { RunScreen } from './RunScreen';
import { SetupScreen, type SetupStep } from './SetupScreen';

/** El inicio: lo que falta por configurar, la tarea en curso o su resultado, o pedir una nueva. */
export function Main({ open, updates }: PageProps) {
  const serviceOn = useServiceOn();
  const hasKey = useHasKey();
  const [allowed] = useAllowedApps();
  const run = useRun();
  const [seenRun, setSeenRun] = useState<number | null>(null);
  // Al marcar la primera app no se sale de golpe: se sigue eligiendo hasta tocar Listo.
  const [choosingApps, setChoosingApps] = useState(allowed.length === 0);
  const starting = useStarting();

  const openSettings = () => open('settings');
  const missing: SetupStep | null = !serviceOn ? 'access' : !hasKey ? 'key' : choosingApps ? 'apps' : null;

  if (run !== null && run.id !== seenRun) return <RunScreen run={run} onClose={() => setSeenRun(run.id)} />;
  // Al abrir la app, Android tarda un instante en conectar el servicio aunque el permiso esté dado.
  if (missing === 'access' && starting && hasKey) return null;
  if (missing !== null) {
    return <SetupScreen step={missing} onDone={() => setChoosingApps(false)} openSettings={openSettings} />;
  }
  return <HomeScreen openSettings={openSettings} updates={updates} />;
}

function useStarting(): boolean {
  const [starting, setStarting] = useState(!PhoneAgent.isServiceOn());
  useEffect(() => {
    const timer = setTimeout(() => setStarting(false), 1600);
    return () => clearTimeout(timer);
  }, []);
  return starting;
}
