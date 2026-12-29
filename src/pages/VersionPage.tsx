import { useState } from 'react';

import PhoneAgent from '../../modules/phone-agent';
import type { PageProps } from '../App';
import { Button, ErrorText, Note, Page, Section } from '../ui';

const phone = PhoneAgent.getPhoneInfo();

export function VersionPage({ onBack, updates }: PageProps) {
  const [asked, setAsked] = useState(false);
  const busy = updates.checking || updates.installing;
  const note = updates.checking
    ? 'Buscando…'
    : updates.next !== null
      ? `Hay una más nueva, la ${updates.next}.`
      : asked && updates.error === null
        ? 'Es la última.'
        : 'Se actualiza desde su página de GitHub.';
  return (
    <Page title="Versión" onBack={onBack}>
      <Section title={`${phone.appName} ${phone.appVersion}`}>
        <Note>{note}</Note>
        <ErrorText>{updates.error}</ErrorText>
        {updates.next !== null ? (
          <Button
            kind="primary"
            title={updates.installing ? 'Bajando…' : 'Actualizar'}
            disabled={busy}
            onPress={() => void updates.install()}
          />
        ) : (
          <Button
            title="Buscar una nueva"
            disabled={busy}
            onPress={() => {
              setAsked(true);
              void updates.check();
            }}
          />
        )}
      </Section>
      <Section title="Este teléfono">
        <Note>
          {phone.model}, Android {phone.androidVersion}
        </Note>
      </Section>
    </Page>
  );
}
