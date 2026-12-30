import { Pressable, StyleSheet, View } from 'react-native';

import PhoneAgent from '../../modules/phone-agent';
import type { PageProps } from '../App';
import { AppIcon } from '../AppPicker';
import { Icon } from '../icons';
import { useChosenModel } from '../models';
import { useOptions } from '../runs';
import { useServiceOn } from '../service';
import { useAllowedApps, useHasKey, useStored } from '../storage';
import { useTheme, useThemeChoice } from '../theme';
import { LinkRow, Page, Segments, styles, Txt } from '../ui';
import { SPEEDS } from './SpeedPage';
import { LANGUAGES } from './VoicePage';

const LOOKS = [
  { key: 'auto', title: 'Auto' },
  { key: 'light', title: 'Claro' },
  { key: 'dark', title: 'Oscuro' },
] as const;

const titleOf = (options: readonly { key: string; title: string }[], key: string) =>
  options.find((option) => option.key === key)?.title;

export function SettingsPage({ open, onBack, updates }: PageProps) {
  const theme = useTheme();
  const [look, setLook] = useThemeChoice();
  const [model] = useChosenModel();
  const [options] = useOptions();
  const [buttonOn] = useStored('button', false);
  const serviceOn = useServiceOn();
  const hasKey = useHasKey();

  return (
    <Page title="Ajustes" onBack={onBack}>
      <View style={local.apps}>
        <Txt weight="medium" color={theme.quiet}>
          Puede usar estas apps
        </Txt>
        <AllowedApps onAdd={() => open('apps')} />
      </View>
      <View>
        <LinkRow label="Modelo" value={model.name.replace(/^[^:]+: /, '')} onPress={() => open('model')} />
        <LinkRow label="Voz" value={titleOf(LANGUAGES, options.language)} onPress={() => open('voice')} />
        <LinkRow label="Velocidad" value={titleOf(SPEEDS, options.speed)} onPress={() => open('speed')} />
        <LinkRow label="Botón flotante" value={buttonOn ? 'Activo' : 'Apagado'} onPress={() => open('button')} />
        <LinkRow label="Tus preferencias" value={options.preferences.trim() || 'Ninguna'} onPress={() => open('preferences')} />
        <LinkRow
          label="Permiso y llave"
          value={serviceOn && hasKey ? 'Listos' : !serviceOn ? 'Falta el permiso' : 'Falta la llave'}
          onPress={() => open('access')}
        />
        <LinkRow label="Comparar modelos" onPress={() => open('measure')} />
        <LinkRow
          label="Versión"
          value={updates.next === null ? PhoneAgent.getPhoneInfo().appVersion : `Hay una nueva, la ${updates.next}`}
          onPress={() => open('version')}
        />
        <LinkRow label="Herramientas de prueba" onPress={() => open('tools')} />
      </View>
      <Segments options={LOOKS} selected={look} onSelect={setLook} />
    </Page>
  );
}

const MAX_ICONS = 4;

function AllowedApps({ onAdd }: { onAdd: () => void }) {
  const theme = useTheme();
  const [allowed] = useAllowedApps();
  const extra = allowed.length - MAX_ICONS;
  return (
    <Pressable
      accessibilityLabel="Elegir apps"
      accessibilityRole="button"
      onPress={onAdd}
      style={({ pressed }) => [local.icons, { opacity: pressed ? 0.6 : 1 }]}
    >
      {allowed.slice(0, MAX_ICONS).map((packageName) => (
        <AppIcon key={packageName} packageName={packageName} />
      ))}
      <View style={[styles.center, local.add, { borderColor: theme.quiet }]}>
        {extra > 0 ? <Txt weight="bold">+{extra}</Txt> : <Icon name="plus" size={24} color={theme.ink} />}
      </View>
    </Pressable>
  );
}

const local = StyleSheet.create({
  apps: { gap: 12 },
  icons: { flexDirection: 'row', gap: 12 },
  add: { width: 56, height: 56, borderRadius: 18, borderWidth: 2, borderStyle: 'dashed' },
});
