import { useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import PhoneAgent, { type Run } from '../../modules/phone-agent';
import { Icon, Shore } from '../icons';
import { costText } from '../runs';
import { useTheme } from '../theme';
import { Appear, Button, Mark, messageOf, styles, Txt } from '../ui';

const TITLES = { done: 'Listo', failed: 'No se pudo', stopped: 'Detenida' } as const;

/** La tarea en curso, o cómo terminó. La pantalla entera es mar. */
export function RunScreen({ run, onClose }: { run: Run; onClose: () => void }) {
  const theme = useTheme();
  const insets = useSafeAreaInsets();
  const [error, setError] = useState<string | null>(null);
  const { outcome } = run;
  const title = outcome ? TITLES[outcome.status] : 'En eso';
  const message = error ?? (outcome ? outcome.message : run.task);

  function repeat() {
    setError(null);
    try {
      PhoneAgent.startTask(run.task, true);
    } catch (caught) {
      setError(messageOf(caught));
    }
  }

  return (
    <View style={[styles.fill, { backgroundColor: theme.sea }]}>
      <Shore color={theme.background} />
      <ScrollView contentContainerStyle={local.content} style={styles.fill}>
        <View style={styles.row}>
          <Txt heading size={title.length > 8 ? 58 : 76} weight="bold" color={theme.onSea} style={styles.fill}>
            {title}
          </Txt>
          {!outcome && <Mark size={44} color={theme.onSea} working />}
        </View>
        <Txt size={message.length <= 90 ? 24 : 19} color={theme.onSea} selectable>
          {message}
        </Txt>
        {outcome && (
          <Txt size={16} color={theme.foam}>
            {Math.round(outcome.seconds)} s, {costText(outcome.costUsd)}
          </Txt>
        )}
        <View style={local.steps}>
          {run.lines.map((line, index) => (
            <Appear key={index} style={local.step}>
              <View style={[styles.center, local.circle, { backgroundColor: line.ok ? theme.foam : theme.tint }]}>
                <Icon name={line.ok ? 'check' : 'alert'} size={18} color={line.ok ? theme.onFoam : theme.onTint} weight={3} />
              </View>
              <View style={styles.fill}>
                <Txt size={19} weight="medium" color={theme.onSea}>
                  {line.what}
                </Txt>
                {!line.ok && (
                  <Txt size={16} color={theme.foam}>
                    {line.result}
                  </Txt>
                )}
              </View>
            </Appear>
          ))}
        </View>
      </ScrollView>
      <View style={[local.actions, { paddingBottom: insets.bottom + 20 }]}>
        {outcome ? (
          <>
            <Button kind="ghost" height={64} size={20} title="Repetir" onPress={repeat} />
            <Button kind="foam" height={64} size={20} wide title="Otra cosa" onPress={onClose} />
          </>
        ) : (
          <Button kind="danger" height={64} size={20} wide stop title="Parar" onPress={() => PhoneAgent.stopTask()} />
        )}
      </View>
    </View>
  );
}

const local = StyleSheet.create({
  content: { paddingHorizontal: 28, paddingTop: 36, paddingBottom: 24, gap: 14 },
  steps: { gap: 14, marginTop: 24 },
  step: { flexDirection: 'row', gap: 14 },
  circle: { width: 30, height: 30, borderRadius: 15 },
  actions: { flexDirection: 'row', gap: 12, paddingHorizontal: 28, paddingTop: 12 },
});
