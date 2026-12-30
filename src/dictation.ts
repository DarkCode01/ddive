import { useState } from 'react';
import { PermissionsAndroid } from 'react-native';

import PhoneAgent from '../modules/phone-agent';
import { messageOf } from './ui';

/** Escucha una frase. `listen` devuelve lo que entendió, o null si no se pudo, con el motivo en `error`. */
export function useDictation() {
  const [listening, setListening] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function listen(): Promise<string | null> {
    setError(null);
    const permission = await PermissionsAndroid.request('android.permission.RECORD_AUDIO');
    if (permission !== 'granted') {
      setError('Sin el permiso del micrófono no puedo oírte.');
      return null;
    }
    setListening(true);
    try {
      return await PhoneAgent.listen();
    } catch (caught) {
      setError(messageOf(caught));
      return null;
    } finally {
      setListening(false);
    }
  }

  return { listening, error, setError, listen };
}
