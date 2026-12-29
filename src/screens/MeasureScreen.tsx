import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import tasks from '../../evals/tasks.json';
import PhoneAgent, { type Run } from '../../modules/phone-agent';
import { type Model, useChosenModel } from '../models';
import { costText, useRun, useStartTask } from '../runs';
import { useHasKey, useStored } from '../storage';
import { Body, Button, Card, colors, ErrorText, messageOf } from '../ui';

type Result = {
  taskId: string;
  modelId: string;
  modelName: string;
  /** Lo que marcaste tú. */
  success: boolean;
  /** Lo que dijo el modelo. */
  claimed: boolean;
  costUsd: number;
  seconds: number;
};

/** La prueba que está corriendo o que espera tu respuesta. */
type Current = { runId: number; taskId: string; model: Model };

/** Corre las mismas 10 tareas con cada modelo y compara. */
export function MeasureScreen() {
  const [results, setResults] = useStored<Result[]>('measurements', []);
  const [current, setCurrent] = useState<Current | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [model] = useChosenModel();
  const hasKey = useHasKey();
  const run = useRun();
  const startTask = useStartTask();

  const doneIds = new Set(results.filter((result) => result.modelId === model.id).map((result) => result.taskId));
  const next = tasks.find((task) => !doneIds.has(task.id));
  const currentTask = tasks.find((task) => task.id === current?.taskId);
  const currentRun = run !== null && run.id === current?.runId ? run : null;

  function start(task: (typeof tasks)[number]) {
    setError(null);
    try {
      startTask(task.task);
      const started = JSON.parse(PhoneAgent.getRun() ?? 'null') as Run | null;
      if (started) setCurrent({ runId: started.id, taskId: task.id, model });
    } catch (caught) {
      setError(messageOf(caught));
    }
  }

  function record(success: boolean) {
    const outcome = currentRun?.outcome;
    if (!current || !outcome) return;
    const result: Result = {
      taskId: current.taskId,
      modelId: current.model.id,
      modelName: current.model.name,
      success,
      claimed: outcome.status === 'done',
      costUsd: outcome.costUsd,
      seconds: outcome.seconds,
    };
    setResults([...results, result]);
    setCurrent(null);
  }

  return (
    <>
      <Card title={`${model.name}: ${doneIds.size} de ${tasks.length}`}>
        {current && currentTask ? (
          <>
            <Body>{currentTask.task}</Body>
            {currentRun?.outcome ? (
              <>
                <Body quiet>Dijo: {currentRun.outcome.message}</Body>
                <Body>¿Lo logró? {currentTask.check}</Body>
                <Button title="Sí" onPress={() => record(true)} />
                <Button kind="plain" title="No" onPress={() => record(false)} />
                <Button kind="plain" title="Descartar esta prueba" onPress={() => setCurrent(null)} />
              </>
            ) : (
              <Button kind="danger" title="Parar" onPress={() => PhoneAgent.stopTask()} />
            )}
          </>
        ) : next ? (
          <>
            <Body>
              {next.app}: {next.task}
            </Body>
            <Button title="Correr esta tarea" disabled={!hasKey || run?.running === true} onPress={() => start(next)} />
            <Body quiet>
              Marca antes las apps de Reloj, Calculadora, Notas y Maps en Ajustes. Al terminar, vuelve aquí y di si lo
              logró.
            </Body>
          </>
        ) : (
          <Body>
            Este modelo ya corrió todas. Elige otro en Ajustes, y borra antes la alarma y las notas que creó este.
          </Body>
        )}
        <ErrorText>{error}</ErrorText>
      </Card>
      {results.length > 0 && (
        <ResultsCard
          results={results}
          onClear={() => setResults(results.filter((result) => result.modelId !== model.id))}
          clearTitle={doneIds.size > 0 ? `Borrar los resultados de ${model.name}` : null}
        />
      )}
    </>
  );
}

type ResultsCardProps = { results: Result[]; onClear: () => void; clearTitle: string | null };

function ResultsCard({ results, onClear, clearTitle }: ResultsCardProps) {
  const rows = [...new Set(results.map((result) => result.modelId))]
    .map((modelId) => {
      const own = results.filter((result) => result.modelId === modelId);
      return {
        modelId,
        name: own[0].modelName,
        total: own.length,
        successes: own.filter((result) => result.success).length,
        // Lo más peligroso: dijo que lo hizo y no era cierto.
        falseClaims: own.filter((result) => result.claimed && !result.success).length,
        cost: own.reduce((sum, result) => sum + result.costUsd, 0) / own.length,
        seconds: own.reduce((sum, result) => sum + result.seconds, 0) / own.length,
      };
    })
    .sort((a, b) => b.successes / b.total - a.successes / a.total || a.cost - b.cost);

  return (
    <Card title="Resultados">
      {rows.map((row) => (
        <View key={row.modelId} style={local.row}>
          <Text style={local.name}>{row.name}</Text>
          <Text style={local.score}>
            {row.successes} de {row.total}
          </Text>
          <Text style={local.detail}>
            {costText(row.cost)} y {Math.round(row.seconds)} s por tarea
            {row.falseClaims > 0 && `. Dijo «listo» sin serlo: ${row.falseClaims}`}
          </Text>
        </View>
      ))}
      <Body quiet>Son pocas tareas: una diferencia de una o dos puede ser suerte.</Body>
      {clearTitle !== null && <Button kind="plain" title={clearTitle} onPress={onClear} />}
    </Card>
  );
}

const local = StyleSheet.create({
  row: { flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'space-between', columnGap: 12 },
  name: { flexShrink: 1, fontSize: 16, fontWeight: '600', color: colors.text },
  score: { fontSize: 16, fontWeight: '700', color: colors.text, fontVariant: ['tabular-nums'] },
  detail: { width: '100%', fontSize: 14, color: colors.quiet },
});
