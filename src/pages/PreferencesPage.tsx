import { StyleSheet } from 'react-native';

import type { PageProps } from '../App';
import { useOptions } from '../runs';
import { Field, Note, Page } from '../ui';

export function PreferencesPage({ onBack }: PageProps) {
  const [options, setOptions] = useOptions();
  return (
    <Page title="Tus preferencias" onBack={onBack}>
      <Field
        accessibilityLabel="Tus preferencias"
        maxLength={1000}
        multiline
        onChangeText={(preferences) => setOptions({ preferences })}
        placeholder="Escribe mis mensajes en tono casual"
        style={local.field}
        value={options.preferences}
      />
      <Note>Se le mandan al modelo con cada tarea. No cambian lo que está bloqueado ni lo que te pregunta.</Note>
    </Page>
  );
}

const local = StyleSheet.create({
  field: { minHeight: 140, textAlignVertical: 'top' },
});
