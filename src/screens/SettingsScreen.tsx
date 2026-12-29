import { useEffect, useState } from 'react';
import { StyleSheet, Switch, Text, TextInput, View } from 'react-native';

import PhoneAgent, { type InstalledApp } from '../../modules/phone-agent';
import { Body, Button, Card, colors, ErrorText, messageOf, styles } from '../ui';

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

export function SettingsScreen() {
  return <AppsCard />;
}

function AppsCard() {
  const [apps, setApps] = useState<InstalledApp[]>([]);
  const [allowed, setAllowed] = useState(() => new Set(PhoneAgent.getAllowedApps()));
  const [query, setQuery] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    PhoneAgent.listApps().then(setApps, (caught) => setError(messageOf(caught)));
  }, []);

  function save(next: Set<string>) {
    PhoneAgent.setAllowedApps([...next]);
    setAllowed(next);
  }

  function toggle(packageName: string, on: boolean) {
    const next = new Set(allowed);
    if (on) next.add(packageName);
    else next.delete(packageName);
    save(next);
  }

  const starters = apps.filter((app) => STARTER_APPS.includes(app.packageName));
  const missingStarters = starters.filter((app) => !allowed.has(app.packageName));
  const visible = apps
    .filter((app) => app.label.toLowerCase().includes(query.trim().toLowerCase()))
    .sort((a, b) => Number(allowed.has(b.packageName)) - Number(allowed.has(a.packageName)));

  return (
    <Card title="Apps que puede usar">
      <Body>
        Solo lee y toca las que marques. Lo que se vea en ellas se manda al modelo, así que no marques las que tengan
        cosas privadas.
      </Body>
      {missingStarters.length > 0 && (
        <Button
          kind="plain"
          title={`Marcar para probar: ${missingStarters.map((app) => app.label).join(', ')}`}
          onPress={() => save(new Set([...allowed, ...missingStarters.map((app) => app.packageName)]))}
        />
      )}
      <TextInput
        accessibilityLabel="Buscar app"
        onChangeText={setQuery}
        placeholder="Buscar app"
        style={styles.input}
        value={query}
      />
      <ErrorText>{error}</ErrorText>
      {visible.map((app) => (
        <View key={app.packageName} style={local.row}>
          <View style={local.name}>
            <Text style={[styles.body, app.forbidden && { color: colors.quiet }]}>{app.label}</Text>
            {app.forbidden && <Text style={local.note}>Bloqueada siempre</Text>}
          </View>
          <Switch
            accessibilityLabel={app.label}
            disabled={app.forbidden}
            onValueChange={(on) => toggle(app.packageName, on)}
            value={!app.forbidden && allowed.has(app.packageName)}
          />
        </View>
      ))}
    </Card>
  );
}

const local = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 48 },
  name: { flex: 1 },
  note: { fontSize: 13, color: colors.quiet },
});
