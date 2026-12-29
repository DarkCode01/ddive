import { useState } from 'react';
import { Text, TextInput } from 'react-native';

import PhoneAgent, { type ActionRequest } from '../../modules/phone-agent';
import { Body, Button, Card, ErrorText, messageOf, styles } from '../ui';

const DELAY = 5;

/** Prueba las piezas sin ningún modelo. */
export function DebugScreen() {
  const [busy, setBusy] = useState(false);
  const [screenText, setScreenText] = useState<string | null>(null);
  const [result, setResult] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [id, setId] = useState('');
  const [text, setText] = useState('');

  async function run(work: () => Promise<void>) {
    setBusy(true);
    setError(null);
    try {
      await work();
    } catch (caught) {
      setError(messageOf(caught));
    } finally {
      setBusy(false);
    }
  }

  const read = () => run(async () => setScreenText(await PhoneAgent.readScreen(DELAY)));
  const act = (request: ActionRequest) =>
    run(async () => setResult(await PhoneAgent.tryAction(JSON.stringify(request), DELAY)));

  const number = Number.parseInt(id, 10);
  const hasNumber = number > 0;

  return (
    <>
      <Card title="Ojos">
        <Body>Toca el botón y abre el Reloj. A los {DELAY} segundos leo lo que haya en pantalla; luego vuelve aquí.</Body>
        <Button title={busy ? 'Esperando…' : `Leer en ${DELAY} segundos`} disabled={busy} onPress={read} />
        <ErrorText>{error}</ErrorText>
        {screenText !== null && (
          <Text selectable style={styles.mono}>
            {screenText}
          </Text>
        )}
      </Card>

      <Card title="Manos">
        <Body>Usa un número de la lista. Toca el botón y vuelve a la misma pantalla antes de {DELAY} segundos.</Body>
        <TextInput
          accessibilityLabel="Número del elemento"
          keyboardType="number-pad"
          onChangeText={setId}
          placeholder="Número"
          style={styles.input}
          value={id}
        />
        <Button
          title={`Tocar en ${DELAY} segundos`}
          disabled={busy || !hasNumber}
          onPress={() => act({ tool: 'tap', id: number })}
        />
        <TextInput
          accessibilityLabel="Texto para escribir"
          onChangeText={setText}
          placeholder="Texto para escribir"
          style={styles.input}
          value={text}
        />
        <Button
          kind="plain"
          title={`Escribir en ${DELAY} segundos`}
          disabled={busy || !hasNumber || text === ''}
          onPress={() => act({ tool: 'type', id: number, text })}
        />
        <Button
          kind="plain"
          title={`Deslizar hacia abajo en ${DELAY} segundos`}
          disabled={busy}
          onPress={() => act({ tool: 'scroll', direction: 'down' })}
        />
        {result !== null && <Body>{result}</Body>}
      </Card>
    </>
  );
}
