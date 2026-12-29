import { useEffect, useState } from 'react';
import { Pressable, StyleSheet, Switch, Text, TextInput, View } from 'react-native';

import PhoneAgent, { type InstalledApp } from '../../modules/phone-agent';
import { priceOf, useChosenModel, useModels } from '../models';
import { useOptions } from '../runs';
import { clearKey, saveKey, useHasKey } from '../storage';
import { Body, Button, Card, colors, ErrorText, messageOf, styles } from '../ui';

// Apps inofensivas para empezar, en teléfonos Google y Samsung.
const STARTER_APPS = [
  'com.google.android.deskclock',
  'com.sec.android.app.clockpackage',
  'com.google.android.calculator',
  'com.sec.android.app.popupcalculator',
  'com.google.android.keep',
  'com.samsung.android.app.notes',
  'com.google.android.apps.maps',
];

export function SettingsScreen() {
  return (
    <>
      <KeyCard />
      <ModelCard />
      <OptionsCard />
      <AppsCard />
    </>
  );
}

function KeyCard() {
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
    <Card title="Tu llave de OpenRouter">
      {hasKey ? (
        <>
          <Body>Hay una llave guardada, cifrada en este teléfono.</Body>
          <Button kind="plain" title="Comprobar" onPress={check} />
          <Button kind="plain" title="Borrar llave" onPress={remove} />
        </>
      ) : (
        <>
          <Body>
            Crea una en openrouter.ai, solo para esta app y con un tope de gasto. Se queda en este teléfono y solo se le
            manda a OpenRouter.
          </Body>
          <TextInput
            accessibilityLabel="Llave de OpenRouter"
            autoCapitalize="none"
            autoComplete="off"
            autoCorrect={false}
            onChangeText={setKey}
            placeholder="sk-or-…"
            secureTextEntry
            style={styles.input}
            value={key}
          />
          <Button title="Guardar" disabled={key.trim() === ''} onPress={save} />
        </>
      )}
      {status !== null && <Body quiet>{status}</Body>}
      <ErrorText>{error}</ErrorText>
    </Card>
  );
}

function OptionsCard() {
  const [options, setOptions] = useOptions();
  const [model] = useChosenModel();
  const enoughAndroid = PhoneAgent.getPhoneInfo().apiLevel >= 34;
  const why = !enoughAndroid
    ? 'Necesita Android 14 o más nuevo.'
    : !model.images
      ? `${model.name} no acepta imágenes.`
      : 'Manda una imagen de la app abierta cuando el texto no alcanza. Cuesta más, y puede mostrar cosas que la lista de texto omite.';

  return (
    <Card title="Voz y capturas">
      <View style={local.row}>
        <Text style={[styles.body, local.name]}>Decir el resultado en voz alta</Text>
        <Switch
          accessibilityLabel="Decir el resultado en voz alta"
          onValueChange={(speak) => setOptions({ ...options, speak })}
          value={options.speak}
        />
      </View>
      <View style={local.row}>
        <View style={local.name}>
          <Text style={styles.body}>Permitir capturas</Text>
          <Text style={local.note}>{why}</Text>
        </View>
        <Switch
          accessibilityLabel="Permitir capturas"
          disabled={!enoughAndroid || !model.images}
          onValueChange={(look) => setOptions({ ...options, look })}
          value={options.look && enoughAndroid && model.images}
        />
      </View>
    </Card>
  );
}

function ModelCard() {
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
  const visible = matches.slice(0, words === '' ? 5 : 20);

  return (
    <Card title="Modelo">
      <Body>
        {chosen.name}
        {models.length > 0 && !models.some((model) => model.id === chosen.id) && ' (ya no aparece en OpenRouter)'}
      </Body>
      <TextInput
        accessibilityLabel="Buscar modelo"
        autoCapitalize="none"
        autoCorrect={false}
        onChangeText={setQuery}
        placeholder={models.length > 0 ? `Buscar entre ${models.length} modelos` : 'Cargando modelos…'}
        style={styles.input}
        value={query}
      />
      {error !== null && (
        <>
          <ErrorText>{error}</ErrorText>
          <Button kind="plain" title="Reintentar" onPress={reload} />
        </>
      )}
      {visible.map((model) => (
        <Pressable
          key={model.id}
          accessibilityRole="radio"
          accessibilityState={{ checked: model.id === chosen.id }}
          onPress={() => choose(model)}
          style={[local.model, model.id === chosen.id && { borderColor: colors.primary, borderWidth: 2 }]}
        >
          <Text style={styles.body}>{model.name}</Text>
          <Text style={local.note}>{priceOf(model)}</Text>
        </Pressable>
      ))}
    </Card>
  );
}

function AppsCard() {
  const [apps, setApps] = useState<InstalledApp[]>([]);
  const [allowed, setAllowed] = useState(() => new Set(PhoneAgent.getAllowedApps()));
  const [query, setQuery] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    PhoneAgent.listApps().then(setApps, (caught) => setError(messageOf(caught)));
  }, []);

  function save(next: Set<string>) {
    PhoneAgent.setAllowedApps([...next]);
    setAllowed(next);
  }

  function toggle(packageName: string, on: boolean) {
    const next = new Set(allowed);
    if (on) next.add(packageName);
    else next.delete(packageName);
    save(next);
  }

  const starters = apps.filter((app) => STARTER_APPS.includes(app.packageName));
  const missingStarters = starters.filter((app) => !allowed.has(app.packageName));
  const visible = apps
    .filter((app) => app.label.toLowerCase().includes(query.trim().toLowerCase()))
    .sort((a, b) => Number(allowed.has(b.packageName)) - Number(allowed.has(a.packageName)));

  return (
    <Card title="Apps que puede usar">
      <Body>
        Solo lee y toca las que marques. Lo que se vea en ellas se manda al modelo, así que no marques las que tengan
        cosas privadas.
      </Body>
      {missingStarters.length > 0 && (
        <Button
          kind="plain"
          title={`Marcar para probar: ${missingStarters.map((app) => app.label).join(', ')}`}
          onPress={() => save(new Set([...allowed, ...missingStarters.map((app) => app.packageName)]))}
        />
      )}
      <TextInput
        accessibilityLabel="Buscar app"
        onChangeText={setQuery}
        placeholder="Buscar app"
        style={styles.input}
        value={query}
      />
      <ErrorText>{error}</ErrorText>
      {visible.map((app) => (
        <View key={app.packageName} style={local.row}>
          <View style={local.name}>
            <Text style={[styles.body, app.forbidden && { color: colors.quiet }]}>{app.label}</Text>
            {app.forbidden && <Text style={local.note}>Bloqueada siempre</Text>}
          </View>
          <Switch
            accessibilityLabel={app.label}
            disabled={app.forbidden}
            onValueChange={(on) => toggle(app.packageName, on)}
            value={!app.forbidden && allowed.has(app.packageName)}
          />
        </View>
      ))}
    </Card>
  );
}

const local = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 48 },
  name: { flex: 1 },
  model: { borderWidth: 1, borderColor: colors.line, borderRadius: 12, padding: 12, gap: 2 },
  note: { fontSize: 13, color: colors.quiet },
});
