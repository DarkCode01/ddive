import type { PageProps } from '../App';
import { useOptions } from '../runs';
import { Page, Section, Segments, SwitchRow } from '../ui';

export const LANGUAGES = [
  { key: 'es', title: 'Español' },
  { key: 'en', title: 'English' },
] as const;

export function VoicePage({ onBack }: PageProps) {
  const [options, setOptions] = useOptions();
  return (
    <Page title="Voz" onBack={onBack}>
      <Section title="Idioma en que hablas">
        <Segments options={LANGUAGES} selected={options.language} onSelect={(language) => setOptions({ language })} />
      </Section>
      <SwitchRow
        label="Decir el resultado en voz alta"
        value={options.speak}
        onChange={(speak) => setOptions({ speak })}
      />
    </Page>
  );
}
