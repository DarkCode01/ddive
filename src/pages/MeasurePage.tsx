import { useState } from 'react';
import { StyleSheet, View } from 'react-native';

import tasks from '../../evals/tasks.json';
import PhoneAgent, { type Run } from '../../modules/phone-agent';
import type { PageProps } from '../App';
import { type Model, useChosenModel } from '../models';
import { costText, useRun } from '../runs';
import { useHasKey, useStored } from '../storage';
import { useTheme } from '../theme';
import { Button, ErrorText, messageOf, Note, Page, Section, Txt } from '../ui';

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
export function MeasurePage({ onBack }: PageProps) {
  const [results, setResults] = useStored<Result[]>('measurements', []);
  // Se guarda porque la página se cierra si sales de ella mientras corre la prueba.
  const [saved, setCurrent] = useStored<Current | null>('measuring', null);
  const [error, setError] = useState<string | null>(null);
  const [model] = useChosenModel();
  const hasKey = useHasKey();
  const run = useRun();
  // Si ya corrió otra tarea, esa prueba no se puede calificar.
  const current = saved !== null && saved.runId === run?.id ? saved : null;

  const doneIds = new Set(results.filter((result) => result.modelId === model.id).map((result) => result.taskId));
  const next = tasks.find((task) => !doneIds.has(task.id));
  const currentTask = tasks.find((task) => task.id === current?.taskId);
  const currentRun = current === null ? null : run;

  function start(task: (typeof tasks)[number]) {
    setError(null);
    try {
      PhoneAgent.startTask(task.task, false);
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
    <Page title="Comparar modelos" onBack={onBack}>
      <Section title={`${model.name}: ${doneIds.size} de ${tasks.length}`}>
        {current && currentTask ? (
          <>
            <Txt>{currentTask.task}</Txt>
            {currentRun?.outcome ? (
              <>
                <Note>Dijo: {currentRun.outcome.message}</Note>
                <Txt>¿Lo logró? {currentTask.check}</Txt>
                <Button kind="primary" title="Sí" onPress={() => record(true)} />
                <Button title="No" onPress={() => record(false)} />
                <Button title="Descartar esta prueba" onPress={() => setCurrent(null)} />
              </>
            ) : (
              <Button kind="danger" title="Parar" onPress={() => PhoneAgent.stopTask()} />
            )}
          </>
        ) : next ? (
          <>
            <Txt>
              {next.app}: {next.task}
            </Txt>
            <Button kind="primary" title="Correr esta tarea" disabled={!hasKey || run?.running === true} onPress={() => start(next)} />
            <Note>
              Marca antes las apps de Reloj, Calculadora, Notas y Maps en Ajustes. Al terminar, vuelve aquí y di si lo
              logró.
            </Note>
          </>
        ) : (
          <Txt>
            Este modelo ya corrió todas. Elige otro en Ajustes, y borra antes la alarma y las notas que creó este.
          </Txt>
        )}
        <ErrorText>{error}</ErrorText>
      </Section>
      {results.length > 0 && (
        <ResultsSection
          results={results}
          onClear={() => setResults(results.filter((result) => result.modelId !== model.id))}
          clearTitle={doneIds.size > 0 ? `Borrar los resultados de ${model.name}` : null}
        />
      )}
    </Page>
  );
}

type ResultsSectionProps = { results: Result[]; onClear: () => void; clearTitle: string | null };

function ResultsSection({ results, onClear, clearTitle }: ResultsSectionProps) {
  const theme = useTheme();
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
    <Section title="Resultados">
      {rows.map((row) => (
        <View key={row.modelId} style={local.row}>
          <View style={local.line}>
            <Txt weight="bold" style={local.name}>
              {row.name}
            </Txt>
            <Txt weight="bold" style={local.score}>
              {row.successes} de {row.total}
            </Txt>
          </View>
          <View style={[local.track, { backgroundColor: theme.soft }]}>
            <View style={{ flex: row.successes, backgroundColor: theme.sea }} />
            <View style={{ flex: row.total - row.successes }} />
          </View>
          <Note>
            {costText(row.cost)} y {Math.round(row.seconds)} s por tarea
            {row.falseClaims > 0 && `. Dijo «listo» sin serlo: ${row.falseClaims}`}
          </Note>
        </View>
      ))}
      <Note>Son pocas tareas: una diferencia de una o dos puede ser suerte.</Note>
      {clearTitle !== null && <Button title={clearTitle} onPress={onClear} />}
    </Section>
  );
}

const local = StyleSheet.create({
  row: { gap: 6 },
  line: { flexDirection: 'row', justifyContent: 'space-between', gap: 12 },
  name: { flexShrink: 1 },
  score: { fontVariant: ['tabular-nums'] },
  track: { flexDirection: 'row', height: 6, borderRadius: 3, overflow: 'hidden' },
});
