import { useEffect, useState } from 'react';

import PhoneAgent, { type Run } from '../modules/phone-agent';
import { useStored } from './storage';

const parse = (json: string | null) => (json === null ? null : (JSON.parse(json) as Run));

/** La tarea en curso, o la última. Se actualiza con cada paso. */
export function useRun(): Run | null {
  const [run, setRun] = useState(() => parse(PhoneAgent.getRun()));
  useEffect(() => {
    const subscription = PhoneAgent.addListener('onRun', (event) => setRun(parse(event.run)));
    return () => subscription.remove();
  }, []);
  return run;
}

export type Options = {
  look: boolean;
  speak: boolean;
  language: 'es' | 'en';
  /** Cómo te gusta que trabaje, en tus palabras. */
  preferences: string;
  speed: 'calm' | 'normal' | 'fast';
  pauseOnTouch: boolean;
};

const DEFAULT_OPTIONS: Options = {
  look: false,
  speak: false,
  language: 'es',
  preferences: '',
  speed: 'normal',
  pauseOnTouch: true,
};

export function useOptions(): [Options, (change: Partial<Options>) => void] {
  const [saved, save] = useStored<Partial<Options>>('options', {});
  const options = { ...DEFAULT_OPTIONS, ...saved };
  return [options, (change) => save({ ...options, ...change })];
}

export function costText(costUsd: number): string {
  return `US$${costUsd.toFixed(4)}`;
}
