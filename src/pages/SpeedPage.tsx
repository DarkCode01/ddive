import type { PageProps } from '../App';
import { useOptions } from '../runs';
import { Note, Page, Segments } from '../ui';

export const SPEEDS = [
  { key: 'calm', title: 'Pausado' },
  { key: 'normal', title: 'Normal' },
  { key: 'fast', title: 'Rápido' },
] as const;

export function SpeedPage({ onBack }: PageProps) {
  const [options, setOptions] = useOptions();
  return (
    <Page title="Velocidad" onBack={onBack}>
      <Segments options={SPEEDS} selected={options.speed} onSelect={(speed) => setOptions({ speed })} />
      <Note>Cambia lo rápido que se mueve entre un toque y otro. El modelo tarda lo mismo en pensar.</Note>
    </Page>
  );
}
