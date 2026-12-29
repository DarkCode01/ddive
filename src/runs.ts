import { useEffect, useState } from 'react';

import PhoneAgent, { type Run, type TaskRequest } from '../modules/phone-agent';
import { useChosenModel } from './models';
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

export type Options = { look: boolean; speak: boolean };

export function useOptions() {
  return useStored<Options>('options', { look: false, speak: false });
}

/** Devuelve una función que empieza una tarea con el modelo y los ajustes elegidos. Lanza un error si no se puede. */
export function useStartTask(): (task: string) => void {
  const [model] = useChosenModel();
  const [options] = useOptions();
  return (task) => {
    const request: TaskRequest = {
      task,
      model: model.id,
      reasoning: model.reasoning,
      look: options.look && model.images,
      speak: options.speak,
    };
    PhoneAgent.startTask(JSON.stringify(request));
  };
}

export function costText(costUsd: number): string {
  return `US$${costUsd.toFixed(4)}`;
}
