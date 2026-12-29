import { useEffect, useState } from 'react';
import { PermissionsAndroid, Pressable, StyleSheet, View } from 'react-native';

import PhoneAgent, { type InstalledApp } from '../../modules/phone-agent';
import type { ScreenProps } from '../App';
import { DebugTools } from '../DebugTools';
import { priceOf, useChosenModel, useModels } from '../models';
import { useOptions } from '../runs';
import { useServiceOn } from '../service';
import { clearKey, saveKey, useAllowedApps, useHasKey, useStored } from '../storage';
import { useTheme } from '../theme';
import type { Updates } from '../updates';
import { Body, Button, ErrorText, Field, Mark, messageOf, Note, Section, Segments, styles, SwitchRow } from '../ui';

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

const LANGUAGES = [
  { key: 'es', title: 'Español' },
  { key: 'en', title: 'English' },
] as const;

const SPEEDS = [
  { key: 'calm', title: 'Pausado' },
  { key: 'normal', title: 'Normal' },
  { key: 'fast', title: 'Rápido' },
] as const;

export function SettingsScreen({ updates }: ScreenProps) {
  const [showTools, setShowTools] = useState(false);
  return (
    <>
      <ServiceSection />
      <KeySection />
      <ModelSection />
      <ButtonSection />
      <WorkSection />
      <VoiceSection />
      <AppsSection />
      <VersionSection updates={updates} />
      <Button
        title={showTools ? 'Ocultar herramientas de prueba' : 'Herramientas de prueba'}
        onPress={() => setShowTools(!showTools)}
      />
      {showTools && <DebugTools />}
    </>
  );
}

function ServiceSection() {
  const theme = useTheme();
  if (useServiceOn()) {
    return (
      <Section>
        <View style={styles.row}>
          <Mark color={theme.good} />
          <Body style={styles.fill}>El permiso de accesibilidad está activo</Body>
        </View>
      </Section>
    );
  }
  return (
    <Section title="Permiso de accesibilidad">
      <Body>Con él, Ddive lee la pantalla y toca en las apps que marques. Actívalo en Ajustes &gt; Accesibilidad.</Body>
      <Note>
        Si Android no te deja, abre la información de la app, toca el menú de tres puntos y elige «Permitir ajustes
        restringidos».
      </Note>
      <Button kind="primary" title="Abrir Accesibilidad" onPress={() => PhoneAgent.openAccessibilitySettings()} />
    </Section>
  );
}

function KeySection() {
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
          <Note>{status ?? 'Guardada y cifrada en este teléfono.'}</Note>
          <View style={local.buttons}>
            <Button wide title="Comprobar" onPress={() => void check()} />
            <Button wide title="Borrar" onPress={remove} />
          </View>
        </>
      ) : (
        <>
          <Body>
            Crea una en openrouter.ai, solo para esta app y con un tope de gasto. Se queda en este teléfono y solo se le
            manda a OpenRouter.
          </Body>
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

function ModelSection() {
  const theme = useTheme();
  const { models, error, reload } = useModels();
  const [chosen, choose] = useChosenModel();
  const [choosing, setChoosing] = useState(false);
  const [query, setQuery] = useState('');

  // Los precios y lo que acepta un modelo cambian: se guarda lo más reciente del que elegiste.
  useEffect(() => {
    const fresh = models.find((model) => model.id === chosen.id);
    if (fresh) choose(fresh);
  }, [models]);

  const words = query.trim().toLowerCase();
  const matches = models.filter((model) => `${model.name} ${model.id}`.toLowerCase().includes(words));
  const visible = matches.slice(0, words === '' ? 5 : 20);
  const gone = models.length > 0 && !models.some((model) => model.id === chosen.id);

  return (
    <Section title="Modelo">
      <View style={styles.row}>
        <View style={styles.fill}>
          <Body>{chosen.name}</Body>
          <Note>{gone ? 'Ya no aparece en OpenRouter. Elige otro.' : models.length > 0 ? priceOf(chosen) : 'Cargando…'}</Note>
        </View>
        <Button title={choosing ? 'Cerrar' : 'Cambiar'} onPress={() => setChoosing(!choosing)} />
      </View>
      {error !== null && (
        <>
          <ErrorText>{error}</ErrorText>
          <Button title="Reintentar" onPress={() => void reload()} />
        </>
      )}
      {choosing && (
        <>
          <Field
            accessibilityLabel="Buscar modelo"
            autoCapitalize="none"
            autoCorrect={false}
            onChangeText={setQuery}
            placeholder={`Buscar entre ${models.length} modelos`}
            value={query}
          />
          {visible.map((model) => (
            <Pressable
              key={model.id}
              accessibilityRole="radio"
              accessibilityState={{ checked: model.id === chosen.id }}
              onPress={() => {
                choose(model);
                setChoosing(false);
              }}
              style={({ pressed }) => [styles.row, pressed && { opacity: 0.6 }]}
            >
              <Mark color={model.id === chosen.id ? theme.accent : theme.line} />
              <View style={styles.fill}>
                <Body>{model.name}</Body>
                <Note>{priceOf(model)}</Note>
              </View>
            </Pressable>
          ))}
        </>
      )}
    </Section>
  );
}

function ButtonSection() {
  const [on, setOn] = useStored('button', false);

  async function toggle(next: boolean) {
    setOn(next);
    PhoneAgent.refreshButton();
    // El micrófono solo se puede pedir desde aquí, no desde el botón. Si dices que no, igual puedes escribir.
    if (next) await PermissionsAndroid.request('android.permission.RECORD_AUDIO');
  }

  return (
    <Section title="Botón flotante">
      <SwitchRow
        label="Mostrar encima de otras apps"
        note="Tócalo para escribir o dictar una tarea sin abrir Ddive. Se arrastra, y se esconde mientras trabaja."
        value={on}
        onChange={(next) => void toggle(next)}
      />
    </Section>
  );
}

function VersionSection({ updates }: { updates: Updates }) {
  const [asked, setAsked] = useState(false);
  const note = updates.checking
    ? 'Buscando…'
    : updates.next !== null
      ? `Hay una más nueva, la ${updates.next}.`
      : asked && updates.error === null
        ? 'Es la última.'
        : 'Se actualiza desde su página de GitHub.';
  return (
    <Section title="Versión">
      <View style={styles.row}>
        <View style={styles.fill}>
          <Body>{PhoneAgent.getPhoneInfo().appVersion}</Body>
          <Note>{note}</Note>
        </View>
        <Button
          title="Buscar"
          disabled={updates.checking || updates.installing}
          onPress={() => {
            setAsked(true);
            void updates.check();
          }}
        />
      </View>
      {updates.next === null && <ErrorText>{updates.error}</ErrorText>}
    </Section>
  );
}

function WorkSection() {
  const [options, setOptions] = useOptions();
  return (
    <Section title="Cómo trabaja">
      <View style={local.group}>
        <Body>Velocidad de los movimientos</Body>
        <Segments options={SPEEDS} selected={options.speed} onSelect={(speed) => setOptions({ speed })} />
      </View>
      <View style={local.group}>
        <Body>Tus preferencias</Body>
        <Field
          accessibilityLabel="Tus preferencias"
          maxLength={1000}
          multiline
          onChangeText={(preferences) => setOptions({ preferences })}
          placeholder="Escribe mis mensajes en tono casual"
          value={options.preferences}
        />
        <Note>Se mandan al modelo con cada tarea. No cambian lo que está bloqueado ni lo que te pregunta.</Note>
      </View>
    </Section>
  );
}

function VoiceSection() {
  const [options, setOptions] = useOptions();
  const [model] = useChosenModel();
  const enoughAndroid = PhoneAgent.getPhoneInfo().apiLevel >= 34;
  const canLook = enoughAndroid && model.images;
  const lookNote = !enoughAndroid
    ? 'Necesita Android 14 o más nuevo.'
    : !model.images
      ? `${model.name} no acepta imágenes.`
      : 'Manda una imagen de la app abierta cuando el texto no alcanza. Cuesta más, y puede mostrar cosas que el texto omite.';

  return (
    <Section title="Voz y capturas">
      <View style={local.group}>
        <Body>Idioma en que hablas</Body>
        <Segments options={LANGUAGES} selected={options.language} onSelect={(language) => setOptions({ language })} />
      </View>
      <SwitchRow
        label="Decir el resultado en voz alta"
        value={options.speak}
        onChange={(speak) => setOptions({ speak })}
      />
      <SwitchRow
        label="Permitir capturas"
        note={lookNote}
        disabled={!canLook}
        value={options.look && canLook}
        onChange={(look) => setOptions({ look })}
      />
    </Section>
  );
}

function AppsSection() {
  const [apps, setApps] = useState<InstalledApp[]>([]);
  const [allowed, setAllowed] = useAllowedApps();
  const [query, setQuery] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    PhoneAgent.listApps().then(setApps, (caught) => setError(messageOf(caught)));
  }, []);

  const isAllowed = (app: InstalledApp) => allowed.includes(app.packageName);

  function toggle(app: InstalledApp, on: boolean) {
    const others = allowed.filter((packageName) => packageName !== app.packageName);
    setAllowed(on ? [...others, app.packageName] : others);
  }

  const missingStarters = apps.filter((app) => STARTER_APPS.includes(app.packageName) && !isAllowed(app));
  const words = query.trim().toLowerCase();
  // Sin buscar se ven solo las marcadas; el resto aparece al escribir.
  const visible = apps.filter((app) => (words === '' ? isAllowed(app) : app.label.toLowerCase().includes(words)));

  return (
    <Section title="Apps que puede usar">
      <Note>
        Solo lee y toca las que marques. Lo que se vea en ellas se manda al modelo, así que no marques las que tengan
        cosas privadas.
      </Note>
      <Field accessibilityLabel="Buscar app" onChangeText={setQuery} placeholder="Buscar una app para agregar" value={query} />
      <ErrorText>{error}</ErrorText>
      {visible.map((app) => (
        <SwitchRow
          key={app.packageName}
          label={app.label}
          note={app.forbidden ? 'Bloqueada siempre' : undefined}
          disabled={app.forbidden}
          value={!app.forbidden && isAllowed(app)}
          onChange={(on) => toggle(app, on)}
        />
      ))}
      {words === '' && missingStarters.length > 0 && (
        <Button
          title={`Agregar ${missingStarters.map((app) => app.label).join(', ')}`}
          onPress={() => setAllowed([...allowed, ...missingStarters.map((app) => app.packageName)])}
        />
      )}
      {words === '' && allowed.length === 0 && <Note>Todavía no marcaste ninguna.</Note>}
      {words !== '' && visible.length === 0 && <Note>No encontré ninguna app con ese nombre.</Note>}
    </Section>
  );
}

const local = StyleSheet.create({
  buttons: { flexDirection: 'row', gap: 8 },
  group: { gap: 8 },
});
