import { useEffect, useState } from 'react';

import PhoneAgent, { type Run } from '../modules/phone-agent';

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

export function costText(costUsd: number): string {
  return `US$${costUsd.toFixed(4)}`;
}
