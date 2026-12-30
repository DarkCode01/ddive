import { useEffect, useState } from 'react';
import { Pressable, View } from 'react-native';

import PhoneAgent from '../../modules/phone-agent';
import type { PageProps } from '../App';
import { priceOf, useChosenModel, useModels } from '../models';
import { useOptions } from '../runs';
import { useTheme } from '../theme';
import { Button, ErrorText, Field, Mark, Note, Page, styles, SwitchRow, Txt } from '../ui';

export function ModelPage({ onBack }: PageProps) {
  const theme = useTheme();
  const { models, error, reload } = useModels();
  const [chosen, choose] = useChosenModel();
  const [query, setQuery] = useState('');

  // Los precios y lo que acepta un modelo cambian: se guarda lo más reciente del que elegiste.
  useEffect(() => {
    const fresh = models.find((model) => model.id === chosen.id);
    if (fresh) choose(fresh);
  }, [models]);

  const words = query.trim().toLowerCase();
  const matches = models.filter((model) => `${model.name} ${model.id}`.toLowerCase().includes(words));
  const visible = matches.slice(0, words === '' ? 6 : 20);
  const gone = models.length > 0 && !models.some((model) => model.id === chosen.id);

  return (
    <Page title="Modelo" onBack={onBack}>
      <View>
        <Txt size={22} weight="bold">
          {chosen.name}
        </Txt>
        <Note>{gone ? 'Ya no aparece en OpenRouter. Elige otro.' : models.length > 0 ? priceOf(chosen) : 'Cargando…'}</Note>
      </View>
      <CaptureSwitch />
      {error !== null && (
        <>
          <ErrorText>{error}</ErrorText>
          <Button title="Reintentar" onPress={() => void reload()} />
        </>
      )}
      <Field
        accessibilityLabel="Buscar modelo"
        autoCapitalize="none"
        autoCorrect={false}
        onChangeText={setQuery}
        placeholder={models.length > 0 ? `Buscar entre ${models.length} modelos` : 'Buscar un modelo'}
        value={query}
      />
      <View>
        {visible.map((model) => (
          <Pressable
            key={model.id}
            accessibilityRole="radio"
            accessibilityState={{ checked: model.id === chosen.id }}
            onPress={() => choose(model)}
            style={({ pressed }) => [styles.row, { paddingVertical: 8, opacity: pressed ? 0.6 : 1 }]}
          >
            <Mark color={model.id === chosen.id ? theme.sea : theme.line} />
            <View style={styles.fill}>
              <Txt weight="medium">{model.name}</Txt>
              <Note>{priceOf(model)}</Note>
            </View>
          </Pressable>
        ))}
      </View>
    </Page>
  );
}

function CaptureSwitch() {
  const [options, setOptions] = useOptions();
  const [model] = useChosenModel();
  const enoughAndroid = PhoneAgent.getPhoneInfo().apiLevel >= 34;
  const canLook = enoughAndroid && model.images;
  const note = !enoughAndroid
    ? 'Necesita Android 14 o más nuevo.'
    : !model.images
      ? `${model.name} no acepta imágenes.`
      : 'Le manda una imagen de la app abierta cuando el texto no alcanza. Cuesta más, y puede mostrar cosas que el texto omite.';
  return (
    <SwitchRow
      label="Permitir capturas"
      note={note}
      disabled={!canLook}
      value={options.look && canLook}
      onChange={(look) => setOptions({ look })}
    />
  );
}
