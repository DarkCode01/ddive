import { useState } from 'react';
import { StyleSheet, View } from 'react-native';

import PhoneAgent from '../../modules/phone-agent';
import type { PageProps } from '../App';
import { Icon } from '../icons';
import { useServiceOn } from '../service';
import { clearKey, saveKey, useHasKey } from '../storage';
import { useTheme } from '../theme';
import { Button, ErrorText, Field, messageOf, Note, Page, Section, styles, Txt } from '../ui';

export function AccessPage({ onBack }: PageProps) {
  return (
    <Page title="Permiso y llave" onBack={onBack}>
      <ServiceSection />
      <KeySection />
    </Page>
  );
}

function ServiceSection() {
  const theme = useTheme();
  const on = useServiceOn();
  return (
    <Section title="Permiso de accesibilidad">
      {on ? (
        <View style={styles.row}>
          <View style={[styles.center, local.circle, { backgroundColor: theme.sea }]}>
            <Icon name="check" size={18} color={theme.onSea} weight={3} />
          </View>
          <Txt style={styles.fill}>Está activo</Txt>
        </View>
      ) : (
        <>
          <Txt>Con él, Ddive lee la pantalla y toca en las apps que marques. Actívalo en Ajustes &gt; Accesibilidad.</Txt>
          <Note>
            Si Android no te deja, abre la información de la app, toca los tres puntos y elige «Permitir ajustes
            restringidos».
          </Note>
          <Button kind="primary" title="Abrir Accesibilidad" onPress={() => PhoneAgent.openAccessibilitySettings()} />
        </>
      )}
    </Section>
  );
}

function KeySection() {
  const theme = useTheme();
  const hasKey = useHasKey();
  const [key, setKey] = useState('');
  const [status, setStatus] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function check() {
    setStatus('Comprobando…');
    setError(null);
    try {
      const remaining = await PhoneAgent.checkKey();
      setStatus(
        remaining === null
          ? 'La llave funciona, pero no tiene tope de gasto. Ponle uno en OpenRouter.'
          : `La llave funciona. Le quedan US$${remaining.toFixed(2)} de su tope.`,
      );
    } catch (caught) {
      setStatus(null);
      setError(messageOf(caught));
    }
  }

  function save() {
    try {
      saveKey(key);
      setKey('');
      void check();
    } catch (caught) {
      setError(messageOf(caught));
    }
  }

  function remove() {
    clearKey();
    setStatus(null);
    setError(null);
  }

  return (
    <Section title="Llave de OpenRouter">
      {hasKey ? (
        <>
          <Txt color={theme.quiet}>{status ?? 'Guardada y cifrada en este teléfono.'}</Txt>
          <View style={local.buttons}>
            <Button wide title="Comprobar" onPress={() => void check()} />
            <Button wide title="Borrar" onPress={remove} />
          </View>
        </>
      ) : (
        <>
          <Txt>
            Crea una en openrouter.ai, solo para esta app y con un tope de gasto. Se queda en este teléfono y solo se le
            manda a OpenRouter.
          </Txt>
          <Field
            accessibilityLabel="Llave de OpenRouter"
            autoCapitalize="none"
            autoComplete="off"
            autoCorrect={false}
            onChangeText={setKey}
            placeholder="sk-or-…"
            secureTextEntry
            value={key}
          />
          <Button kind="primary" title="Guardar" disabled={key.trim() === ''} onPress={save} />
        </>
      )}
      <ErrorText>{error}</ErrorText>
    </Section>
  );
}

const local = StyleSheet.create({
  buttons: { flexDirection: 'row', gap: 12 },
  circle: { width: 30, height: 30, borderRadius: 15 },
});
