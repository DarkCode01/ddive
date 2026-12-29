import { useState } from 'react';
import { PermissionsAndroid, Pressable, StyleSheet, Text, View } from 'react-native';

import PhoneAgent, { type Run } from '../../modules/phone-agent';
import type { ScreenProps } from '../App';
import { useChosenModel } from '../models';
import { costText, useRun } from '../runs';
import { useServiceOn } from '../service';
import { useAllowedApps, useHasKey } from '../storage';
import { useTheme } from '../theme';
import { Appear, Body, Button, ErrorText, Field, Mark, messageOf, Note, Section, styles, Title } from '../ui';

const EXAMPLES = ['Pon una alarma para mañana a las 7', 'Pon un temporizador de 5 minutos', '¿Cuánto es 1847 por 23?'];

const TITLES = { done: 'Listo', failed: 'No se pudo', stopped: 'Detenida' } as const;

export function TaskScreen({ openSettings }: ScreenProps) {
  const [task, setTask] = useState('');
  const [listening, setListening] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [model] = useChosenModel();
  const ready = useMissing().length === 0;
  const run = useRun();
  const running = run?.running ?? false;

  function start() {
    setError(null);
    try {
      PhoneAgent.startTask(task.trim());
    } catch (caught) {
      setError(messageOf(caught));
    }
  }

  async function dictate() {
    setError(null);
    const permission = await PermissionsAndroid.request('android.permission.RECORD_AUDIO');
    if (permission !== 'granted') {
      setError('Sin el permiso del micrófono no puedo oírte.');
      return;
    }
    setListening(true);
    try {
      setTask(await PhoneAgent.listen());
    } catch (caught) {
      setError(messageOf(caught));
    } finally {
      setListening(false);
    }
  }

  return (
    <>
      <SetupSection openSettings={openSettings} />
      <Section title="¿Qué hago?">
        <Field
          accessibilityLabel="Tarea"
          editable={!running}
          multiline
          onChangeText={setTask}
          placeholder="Escríbelo como se lo dirías a alguien"
          style={local.task}
          value={task}
        />
        {task === '' && !running && (
          <View style={local.examples}>
            {EXAMPLES.map((example) => (
              <Example key={example} text={example} onPress={() => setTask(example)} />
            ))}
          </View>
        )}
        <View style={local.actions}>
          {running ? (
            <Button wide kind="danger" title="Parar" onPress={() => PhoneAgent.stopTask()} />
          ) : (
            <>
              <Button title={listening ? 'Te escucho…' : 'Dictar'} disabled={listening} onPress={() => void dictate()} />
              <Button wide kind="primary" title="Empezar" disabled={!ready || listening || task.trim() === ''} onPress={start} />
            </>
          )}
        </View>
        <ErrorText>{error}</ErrorText>
        <Note>Con {model.name}</Note>
      </Section>
      {run !== null && <RunSection key={run.id} run={run} />}
    </>
  );
}

function Example({ text, onPress }: { text: string; onPress: () => void }) {
  const theme = useTheme();
  return (
    <Pressable
      accessibilityRole="button"
      onPress={onPress}
      style={({ pressed }) => [local.example, { borderColor: theme.line, opacity: pressed ? 0.6 : 1 }]}
    >
      <Text style={[styles.note, { color: theme.text }]}>{text}</Text>
    </Pressable>
  );
}

/** Lo que falta antes de la primera tarea, en orden. */
function useMissing(): string[] {
  const serviceOn = useServiceOn();
  const hasKey = useHasKey();
  const [allowed] = useAllowedApps();
  return [
    ...(serviceOn ? [] : ['Activar el permiso de accesibilidad']),
    ...(hasKey ? [] : ['Guardar tu llave de OpenRouter']),
    ...(allowed.length > 0 ? [] : ['Marcar al menos una app']),
  ];
}

function SetupSection({ openSettings }: Pick<ScreenProps, 'openSettings'>) {
  const missing = useMissing();
  if (missing.length === 0) return null;
  return (
    <Section title="Antes de empezar">
      {missing.map((step, index) => (
        <Body key={step}>
          {index + 1}. {step}
        </Body>
      ))}
      <Button kind="primary" title="Ir a Ajustes" onPress={openSettings} />
    </Section>
  );
}

function RunSection({ run }: { run: Run }) {
  const theme = useTheme();
  const { outcome } = run;
  const color = !outcome ? theme.accent : outcome.status === 'done' ? theme.good : theme.bad;
  return (
    <Appear>
      <Section>
        <View style={local.runHeader}>
          <Mark color={color} working={run.running} />
          <Title style={styles.fill}>{outcome ? TITLES[outcome.status] : 'Trabajando'}</Title>
          {outcome && (
            <Note style={local.numbers}>
              {Math.round(outcome.seconds)} s, {costText(outcome.costUsd)}
            </Note>
          )}
        </View>
        <Body>{outcome ? outcome.message : run.task}</Body>
        {run.lines.length > 0 && (
          <View>
            {run.lines.map((line, index) => (
              <Appear key={index}>
                <View style={local.step}>
                  <View style={local.rail}>
                    <View style={[local.dot, { backgroundColor: line.ok ? theme.good : theme.bad }]} />
                    {index < run.lines.length - 1 && <View style={[local.line, { backgroundColor: theme.line }]} />}
                  </View>
                  <View style={local.stepText}>
                    <Note style={{ color: theme.text }}>{line.what}</Note>
                    {!line.ok && <Note>{line.result}</Note>}
                  </View>
                </View>
              </Appear>
            ))}
          </View>
        )}
      </Section>
    </Appear>
  );
}

const local = StyleSheet.create({
  task: { minHeight: 96, textAlignVertical: 'top' },
  examples: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  example: { borderWidth: 1, borderRadius: 18, paddingHorizontal: 12, paddingVertical: 8 },
  actions: { flexDirection: 'row', gap: 8 },
  runHeader: { flexDirection: 'row', alignItems: 'center', gap: 10 },
  numbers: { fontVariant: ['tabular-nums'] },
  step: { flexDirection: 'row', gap: 12 },
  rail: { width: 22, alignItems: 'center' },
  dot: { width: 8, height: 8, borderRadius: 4, marginTop: 6 },
  line: { width: 1, flex: 1, marginTop: 4, marginBottom: -2 },
  stepText: { flex: 1, paddingBottom: 12 },
});
