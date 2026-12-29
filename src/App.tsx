import { StatusBar } from 'expo-status-bar';
import { type ComponentType, useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';

import PhoneAgent from '../modules/phone-agent';
import { MeasureScreen } from './screens/MeasureScreen';
import { SettingsScreen } from './screens/SettingsScreen';
import { TaskScreen } from './screens/TaskScreen';
import { useTheme } from './theme';
import { Mark, Note, Segments, Title } from './ui';

const phone = PhoneAgent.getPhoneInfo();

type TabKey = 'task' | 'measure' | 'settings';

export type ScreenProps = { openSettings: () => void };

const TABS: { key: TabKey; title: string; Screen: ComponentType<ScreenProps> }[] = [
  { key: 'task', title: 'Tarea', Screen: TaskScreen },
  { key: 'measure', title: 'Medir', Screen: MeasureScreen },
  { key: 'settings', title: 'Ajustes', Screen: SettingsScreen },
];

export default function App() {
  return (
    <SafeAreaProvider>
      <Tabs />
    </SafeAreaProvider>
  );
}

function Tabs() {
  const theme = useTheme();
  const insets = useSafeAreaInsets();
  const [tab, setTab] = useState<TabKey>('task');

  return (
    <View style={[styles.screen, { backgroundColor: theme.background }]}>
      <StatusBar style="auto" />
      <View style={[styles.header, { paddingTop: insets.top + 12 }]}>
        <View style={styles.brand}>
          <Mark size={26} color={theme.accent} />
          <Title style={styles.name}>{phone.appName}</Title>
          <Note style={styles.phone}>
            {phone.model}, Android {phone.androidVersion}
          </Note>
        </View>
        <Segments role="tab" options={TABS} selected={tab} onSelect={setTab} />
      </View>
      {/* Las pestañas siguen montadas al cambiar, para no perder lo que estabas haciendo. */}
      {TABS.map(({ key, Screen }) => (
        <ScrollView
          key={key}
          contentContainerStyle={[styles.content, { paddingBottom: insets.bottom + 32 }]}
          keyboardShouldPersistTaps="handled"
          style={{ display: key === tab ? 'flex' : 'none' }}
        >
          <Screen openSettings={() => setTab('settings')} />
        </ScrollView>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1 },
  header: { paddingHorizontal: 16, paddingBottom: 12, gap: 16 },
  brand: { flexDirection: 'row', alignItems: 'center', gap: 10, paddingHorizontal: 4 },
  name: { fontSize: 22, lineHeight: 28 },
  phone: { flex: 1, textAlign: 'right' },
  content: { paddingHorizontal: 16, gap: 12 },
});
