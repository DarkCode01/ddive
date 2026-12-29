import { useState } from 'react';
import { TextInput } from 'react-native';

import PhoneAgent, { type Run } from '../../modules/phone-agent';
import { useChosenModel } from '../models';
import { costText, useRun } from '../runs';
import { useHasKey } from '../storage';
import { Body, Button, Card, ErrorText, messageOf, styles } from '../ui';

const TITLES = { done: 'Listo', failed: 'No se pudo', stopped: 'Detenida' } as const;

export function TaskScreen() {
  const [task, setTask] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [model] = useChosenModel();
  const hasKey = useHasKey();
  const run = useRun();
  const running = run?.running ?? false;

  function start() {
    setError(null);
    try {
      PhoneAgent.startTask(task.trim(), model.id, model.reasoning);
    } catch (caught) {
      setError(messageOf(caught));
    }
  }

  return (
    <>
      <Card title="¿Qué hago?">
        <TextInput
          accessibilityLabel="Tarea"
          editable={!running}
          multiline
          onChangeText={setTask}
          placeholder="Pon una alarma para mañana a las 7"
          style={[styles.input, { minHeight: 88, textAlignVertical: 'top' }]}
          value={task}
        />
        {running ? (
          <Button kind="danger" title="Parar" onPress={() => PhoneAgent.stopTask()} />
        ) : (
          <Button title="Empezar" disabled={!hasKey || task.trim() === ''} onPress={start} />
        )}
        <Body quiet>{hasKey ? `Con ${model.name}` : 'Falta tu llave de OpenRouter. Ponla en Ajustes.'}</Body>
        <ErrorText>{error}</ErrorText>
      </Card>
      {run !== null && <RunCard run={run} />}
    </>
  );
}

function RunCard({ run }: { run: Run }) {
  const { outcome } = run;
  return (
    <Card title={outcome ? TITLES[outcome.status] : 'Trabajando'}>
      <Body quiet>{run.task}</Body>
      {outcome && <Body>{outcome.message}</Body>}
      {run.lines.map((line, index) => (
        <Body key={index} quiet>
          {index + 1}. {line}
        </Body>
      ))}
      {outcome && (
        <Body quiet>
          {outcome.steps} pasos, {Math.round(outcome.seconds)} s, {costText(outcome.costUsd)}
        </Body>
      )}
    </Card>
  );
}
