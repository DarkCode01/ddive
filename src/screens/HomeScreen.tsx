import { useState } from 'react';
import { Pressable, ScrollView, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import PhoneAgent from '../../modules/phone-agent';
import { useDictation } from '../dictation';
import { Icon } from '../icons';
import { useStored } from '../storage';
import { useTheme } from '../theme';
import { Appear, Button, ErrorText, Field, messageOf, Note, RoundButton, Sea, styles, Txt } from '../ui';
import type { Updates } from '../updates';

// Lo que se ofrece mientras no hayas pedido nada. No tocan nada delicado.
const EXAMPLES = ['Pon una alarma para mañana a las 7', 'Pon un temporizador de 5 minutos', '¿Cuánto es 1847 por 23?'];

/** Pedir una tarea: hablando, escribiendo, o repitiendo una de las últimas con un toque. */
export function HomeScreen({ openSettings, updates }: { openSettings: () => void; updates: Updates }) {
  const theme = useTheme();
  const insets = useSafeAreaInsets();
  const [recent] = useStored<string[]>('recent', []);
  // null mientras se ofrece hablar; un texto mientras se escribe.
  const [draft, setDraft] = useState<string | null>(null);
  const { listening, error, setError, listen } = useDictation();

  function start(task: string) {
    setError(null);
    try {
      PhoneAgent.startTask(task.trim(), true);
    } catch (caught) {
      setError(messageOf(caught));
    }
  }

  // No empieza sola: primero ves lo que entendió.
  async function speak() {
    const words = await listen();
    if (words !== null) setDraft(words);
  }

  const writing = draft !== null;
  return (
    <View style={styles.fill}>
      <ScrollView
        contentContainerStyle={[local.top, { paddingTop: insets.top + 12 }]}
        keyboardShouldPersistTaps="handled"
        style={styles.fill}
      >
        <View style={local.gear}>
          <RoundButton icon="gear" label="Ajustes" onPress={openSettings} size={48} iconSize={26} color={theme.ink} />
        </View>
        {!writing && (
          <Txt heading size={48} weight="bold" style={local.title}>
            ¿Qué hago por ti?
          </Txt>
        )}
        {updates.next !== null && !writing && <UpdateCard updates={updates} />}
        <ErrorText>{error}</ErrorText>
        {!writing &&
          (recent.length > 0 ? recent : EXAMPLES).map((task) => (
            <Pressable
              key={task}
              accessibilityRole="button"
              onPress={() => start(task)}
              style={({ pressed }) => [local.again, { opacity: pressed ? 0.6 : 1 }]}
            >
              <Icon name="again" size={22} color={theme.quiet} />
              <Txt size={19} weight="medium" lines={2} style={styles.fill}>
                {task}
              </Txt>
            </Pressable>
          ))}
      </ScrollView>

      {writing ? (
        <Sea style={local.write}>
          <Txt heading size={36} weight="bold" color={theme.onSea}>
            ¿Qué hago por ti?
          </Txt>
          <Field
            accessibilityLabel="Tarea"
            autoFocus={draft === ''}
            foam
            multiline
            onChangeText={setDraft}
            placeholder={EXAMPLES[0]}
            style={local.field}
            value={draft}
          />
          <View style={local.actions}>
            <RoundButton
              icon="mic"
              label="Dictar"
              beating={listening}
              disabled={listening}
              onPress={() => void speak()}
              size={64}
              iconSize={28}
              color={theme.onSea}
              border={theme.foam}
            />
            <Button
              kind="foam"
              wide
              height={64}
              size={21}
              title={listening ? 'Te escucho…' : 'Empezar'}
              disabled={listening || draft.trim() === ''}
              onPress={() => start(draft)}
            />
          </View>
          <Button kind="bare" height={48} title="Cancelar" onPress={() => setDraft(null)} />
        </Sea>
      ) : (
        <Sea style={local.talk}>
          <RoundButton
            icon="mic"
            label="Hablar"
            beating={listening}
            disabled={listening}
            onPress={() => void speak()}
            size={124}
            iconSize={54}
            background={theme.foam}
            color={theme.onFoam}
          />
          <Txt size={21} weight="bold" color={theme.onSea}>
            {listening ? 'Te escucho…' : 'Toca y habla'}
          </Txt>
          <View style={local.pill}>
            <Button kind="ghost" title="o escríbelo aquí" onPress={() => setDraft('')} />
          </View>
        </Sea>
      )}
    </View>
  );
}

function UpdateCard({ updates }: { updates: Updates }) {
  const theme = useTheme();
  return (
    <Appear style={[local.update, { backgroundColor: theme.soft }]}>
      <View style={styles.row}>
        <View style={styles.fill}>
          <Txt weight="bold">Hay una versión nueva</Txt>
          <Note>La {updates.next}</Note>
        </View>
        <Button
          kind="primary"
          height={48}
          title={updates.installing ? 'Bajando…' : 'Actualizar'}
          disabled={updates.installing}
          onPress={() => void updates.install()}
        />
      </View>
      <ErrorText>{updates.error}</ErrorText>
    </Appear>
  );
}

const local = StyleSheet.create({
  top: { paddingHorizontal: 28, paddingBottom: 12 },
  gear: { alignItems: 'flex-end', marginRight: -11 },
  title: { maxWidth: 280, marginTop: 8, marginBottom: 20 },
  again: { flexDirection: 'row', alignItems: 'center', gap: 14, minHeight: 52, paddingVertical: 6 },
  talk: { alignItems: 'center', gap: 16, paddingTop: 48 },
  pill: { alignSelf: 'stretch' },
  write: { gap: 18, paddingHorizontal: 24 },
  field: { maxHeight: 150, textAlignVertical: 'center' },
  actions: { flexDirection: 'row', gap: 12 },
  update: { borderRadius: 28, paddingHorizontal: 20, paddingVertical: 8, marginBottom: 12, gap: 8 },
});
