import { PermissionsAndroid } from 'react-native';

import PhoneAgent from '../../modules/phone-agent';
import type { PageProps } from '../App';
import { useStored } from '../storage';
import { Page, SwitchRow } from '../ui';

export function ButtonPage({ onBack }: PageProps) {
  const [on, setOn] = useStored('button', false);

  async function toggle(next: boolean) {
    setOn(next);
    PhoneAgent.refreshButton();
    // El micrófono solo se puede pedir desde aquí, no desde el botón. Si dices que no, igual puedes escribir.
    if (next) await PermissionsAndroid.request('android.permission.RECORD_AUDIO');
  }

  return (
    <Page title="Botón flotante" onBack={onBack}>
      <SwitchRow
        label="Mostrar encima de otras apps"
        note="Tócalo para hablar o escribir una tarea sin abrir Ddive. Se arrastra, y se esconde mientras trabaja."
        value={on}
        onChange={(next) => void toggle(next)}
      />
    </Page>
  );
}
