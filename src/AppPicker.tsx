import { useEffect, useState } from 'react';
import { Image, Pressable, StyleSheet, View } from 'react-native';

import PhoneAgent, { type InstalledApp } from '../modules/phone-agent';
import { Icon } from './icons';
import { useAllowedApps } from './storage';
import { useTheme } from './theme';
import { ErrorText, Field, messageOf, Note, styles, Txt } from './ui';

// Apps inofensivas para empezar, en teléfonos Google y Samsung.
const STARTER_APPS = [
  'com.google.android.deskclock',
  'com.sec.android.app.clockpackage',
  'com.google.android.calculator',
  'com.sec.android.app.popupcalculator',
  'com.google.android.keep',
  'com.samsung.android.app.notes',
  'com.google.android.apps.maps',
];

const SHOWN = 20;

/** Las apps del teléfono con su ícono. Tocar una la marca o la quita. */
export function AppPicker() {
  const theme = useTheme();
  const [apps, setApps] = useState<InstalledApp[]>([]);
  const [allowed, setAllowed] = useAllowedApps();
  // Las que ya estaban marcadas al abrir van primero, y no saltan de lugar al tocarlas.
  const [first] = useState(allowed);
  const [query, setQuery] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    PhoneAgent.listApps().then(setApps, (caught) => setError(messageOf(caught)));
  }, []);

  function toggle(packageName: string) {
    setAllowed(allowed.includes(packageName) ? allowed.filter((other) => other !== packageName) : [...allowed, packageName]);
  }

  const words = query.trim().toLowerCase();
  const rank = (app: InstalledApp) =>
    first.includes(app.packageName) ? 0 : STARTER_APPS.includes(app.packageName) ? 1 : 2;
  const visible =
    words === ''
      ? apps.filter((app) => !app.forbidden).sort((a, b) => rank(a) - rank(b)).slice(0, SHOWN)
      : apps.filter((app) => app.label.toLowerCase().includes(words));

  return (
    <View style={local.group}>
      <Field accessibilityLabel="Buscar app" onChangeText={setQuery} placeholder="Buscar una app" value={query} />
      <ErrorText>{error}</ErrorText>
      <View style={local.grid}>
        {visible.map((app) => {
          const on = !app.forbidden && allowed.includes(app.packageName);
          return (
            <Pressable
              key={app.packageName}
              accessibilityRole="checkbox"
              accessibilityState={{ checked: on, disabled: app.forbidden }}
              accessibilityLabel={app.forbidden ? `${app.label}, bloqueada siempre` : app.label}
              disabled={app.forbidden}
              onPress={() => toggle(app.packageName)}
              style={({ pressed }) => [local.app, { opacity: app.forbidden ? 0.4 : pressed ? 0.6 : 1 }]}
            >
              <View style={[styles.center, local.frame, { borderColor: on ? theme.sea : 'transparent' }]}>
                <AppIcon packageName={app.packageName} label={app.label} />
                {on && (
                  <View style={[styles.center, local.badge, { backgroundColor: theme.sea, borderColor: theme.background }]}>
                    <Icon name="check" size={14} color={theme.onSea} weight={3.5} />
                  </View>
                )}
              </View>
              <Txt size={14} lines={2} style={styles.centerText}>
                {app.forbidden ? 'Bloqueada siempre' : app.label}
              </Txt>
            </Pressable>
          );
        })}
      </View>
      {words !== '' && visible.length === 0 && <Note>No encontré ninguna app con ese nombre.</Note>}
    </View>
  );
}

// Un ícono no cambia mientras la app está abierta.
const icons = new Map<string, string | null>();

/** El ícono de una app, o su inicial mientras carga. */
export function AppIcon({ packageName, label = '' }: { packageName: string; label?: string }) {
  const theme = useTheme();
  const [uri, setUri] = useState(icons.get(packageName) ?? null);

  useEffect(() => {
    if (icons.has(packageName)) return;
    let mounted = true;
    PhoneAgent.getAppIcon(packageName).then(
      (icon) => {
        icons.set(packageName, icon);
        if (mounted) setUri(icon);
      },
      // Sin ícono se queda la inicial.
      () => {},
    );
    return () => {
      mounted = false;
    };
  }, [packageName]);

  if (uri !== null) return <Image source={{ uri }} style={local.icon} />;
  return (
    <View style={[styles.center, local.icon, { backgroundColor: theme.sea }]}>
      <Txt size={24} weight="bold" color={theme.onSea}>
        {label.charAt(0)}
      </Txt>
    </View>
  );
}

const local = StyleSheet.create({
  group: { gap: 16 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', rowGap: 16 },
  app: { width: '25%', alignItems: 'center', gap: 6, paddingHorizontal: 2 },
  frame: { width: 68, height: 68, borderRadius: 24, borderWidth: 3 },
  icon: { width: 56, height: 56, borderRadius: 18 },
  badge: { position: 'absolute', right: -6, bottom: -6, width: 26, height: 26, borderRadius: 13, borderWidth: 2 },
});
