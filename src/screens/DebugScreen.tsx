import { useState } from 'react';
import { Text } from 'react-native';

import PhoneAgent from '../../modules/phone-agent';
import { Body, Button, Card, ErrorText, messageOf, styles } from '../ui';

const DELAY = 5;

/** Prueba las piezas sin ningún modelo. */
export function DebugScreen() {
  const [busy, setBusy] = useState(false);
  const [screenText, setScreenText] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function read() {
    setBusy(true);
    setError(null);
    try {
      setScreenText(await PhoneAgent.readScreen(DELAY));
    } catch (caught) {
      setError(messageOf(caught));
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <Card title="Ojos">
        <Body>Toca el botón y abre el Reloj. A los {DELAY} segundos leo lo que haya en pantalla; luego vuelve aquí.</Body>
        <Button title={busy ? 'Esperando…' : `Leer en ${DELAY} segundos`} disabled={busy} onPress={read} />
        <ErrorText>{error}</ErrorText>
      </Card>
      {screenText !== null && (
        <Card title="Lo que vi">
          <Text selectable style={styles.mono}>
            {screenText}
          </Text>
        </Card>
      )}
    </>
  );
}
