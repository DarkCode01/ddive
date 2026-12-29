import { useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import PhoneAgent from '../../modules/phone-agent';
import { AppPicker } from '../AppPicker';
import { Icon, type IconName } from '../icons';
import { saveKey, useAllowedApps } from '../storage';
import { useTheme } from '../theme';
import { Button, ErrorText, Field, messageOf, Note, RoundButton, Sea, styles, Txt } from '../ui';

export type SetupStep = 'access' | 'key' | 'apps';

const STEPS: { key: SetupStep; label: string; icon: IconName }[] = [
  { key: 'access', label: 'Permiso', icon: 'eye' },
  { key: 'key', label: 'Tu llave', icon: 'key' },
  { key: 'apps', label: 'Tus apps', icon: 'apps' },
];

type SetupScreenProps = { step: SetupStep; onDone: () => void; openSettings: () => void };

/** Lo que hace falta antes de la primera tarea, un paso a la vez y sin salir de aquí. */
export function SetupScreen({ step, onDone, openSettings }: SetupScreenProps) {
  const theme = useTheme();
  const insets = useSafeAreaInsets();
  const Step = { access: AccessStep, key: KeyStep, apps: AppsStep }[step];
  const current = STEPS.findIndex(({ key }) => key === step);

  const progress = (
    <View style={local.steps}>
      {STEPS.map(({ key, label, icon }, index) => {
        const on = index <= current;
        return (
          <View key={key} style={local.step}>
            <View style={[styles.center, local.circle, { borderColor: theme.foam }, on && { backgroundColor: theme.foam }]}>
              <Icon name={index < current ? 'check' : icon} size={26} color={on ? theme.onFoam : theme.foam} />
            </View>
            <Txt size={16} weight={index === current ? 'bold' : 'regular'} color={theme.onSea}>
              {label}
            </Txt>
          </View>
        );
      })}
    </View>
  );

  return (
    <View style={[styles.fill, { paddingTop: insets.top }]}>
      <View style={local.gear}>
        <RoundButton icon="gear" label="Ajustes" onPress={openSettings} size={48} iconSize={26} color={theme.ink} />
      </View>
      <Step progress={progress} onDone={onDone} />
    </View>
  );
}

type StepProps = { progress: React.ReactNode; onDone: () => void };

function Layout(props: { title: string; text: string; above?: React.ReactNode; children: React.ReactNode }) {
  const theme = useTheme();
  return (
    <>
      <ScrollView contentContainerStyle={local.top} keyboardShouldPersistTaps="handled" style={styles.fill}>
        <Txt heading size={44} weight="bold">
          {props.title}
        </Txt>
        <Txt size={19} color={theme.quiet}>
          {props.text}
        </Txt>
        {props.above}
      </ScrollView>
      <Sea style={local.bottom}>{props.children}</Sea>
    </>
  );
}

function AccessStep({ progress }: StepProps) {
  const [tried, setTried] = useState(false);
  return (
    <Layout
      title="Déjame ver tu pantalla"
      text="Así puedo leer y tocar por ti. Solo en las apps que tú elijas."
      above={
        tried && (
          <Note>
            En Accesibilidad, busca Ddive y actívalo. Si Android no te deja, abre la información de la app, toca los tres
            puntos y elige «Permitir ajustes restringidos».
          </Note>
        )
      }
    >
      {progress}
      <Button
        kind="foam"
        height={64}
        size={21}
        title="Activar el permiso"
        onPress={() => {
          setTried(true);
          PhoneAgent.openAccessibilitySettings();
        }}
      />
    </Layout>
  );
}

function KeyStep({ progress }: StepProps) {
  const [key, setKey] = useState('');
  const [error, setError] = useState<string | null>(null);

  function save() {
    try {
      saveKey(key);
    } catch (caught) {
      setError(messageOf(caught));
    }
  }

  return (
    <Layout
      title="Dame tu llave"
      text="Crea una en openrouter.ai, solo para esta app y con un tope de gasto. Se queda en este teléfono y solo se le manda a OpenRouter."
      above={<ErrorText>{error}</ErrorText>}
    >
      {progress}
      <Field
        accessibilityLabel="Llave de OpenRouter"
        autoCapitalize="none"
        autoComplete="off"
        autoCorrect={false}
        foam
        onChangeText={setKey}
        placeholder="sk-or-…"
        secureTextEntry
        value={key}
      />
      <Button kind="foam" height={64} size={21} title="Guardar" disabled={key.trim() === ''} onPress={save} />
    </Layout>
  );
}

function AppsStep({ progress, onDone }: StepProps) {
  const [allowed] = useAllowedApps();
  return (
    <Layout
      title="¿Qué apps puedo usar?"
      text="Empieza con una o dos. Lo que se vea en ellas se le manda al modelo, así que deja fuera las que tengan cosas privadas."
      above={<AppPicker />}
    >
      {progress}
      <Button kind="foam" height={64} size={21} title="Listo" disabled={allowed.length === 0} onPress={onDone} />
    </Layout>
  );
}

const local = StyleSheet.create({
  gear: { alignItems: 'flex-end', paddingRight: 17, paddingTop: 12 },
  top: { paddingHorizontal: 28, paddingBottom: 16, gap: 18 },
  bottom: { gap: 22 },
  steps: { flexDirection: 'row', gap: 10 },
  step: { flex: 1, alignItems: 'center', gap: 10 },
  circle: { width: 60, height: 60, borderRadius: 30, borderWidth: 2 },
});
