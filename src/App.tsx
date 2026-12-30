import { StatusBar } from 'expo-status-bar';
import { type ComponentType, useEffect, useState } from 'react';
import { BackHandler, KeyboardAvoidingView, StyleSheet } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';

import { AccessPage } from './pages/AccessPage';
import { AppsPage } from './pages/AppsPage';
import { ButtonPage } from './pages/ButtonPage';
import { MeasurePage } from './pages/MeasurePage';
import { ModelPage } from './pages/ModelPage';
import { PreferencesPage } from './pages/PreferencesPage';
import { SettingsPage } from './pages/SettingsPage';
import { SpeedPage } from './pages/SpeedPage';
import { ToolsPage } from './pages/ToolsPage';
import { VersionPage } from './pages/VersionPage';
import { VoicePage } from './pages/VoicePage';
import { Main } from './screens/Main';
import { useIsDark, useTheme } from './theme';
import { type Updates, useUpdates } from './updates';

const PAGES = {
  settings: SettingsPage,
  model: ModelPage,
  voice: VoicePage,
  speed: SpeedPage,
  button: ButtonPage,
  preferences: PreferencesPage,
  access: AccessPage,
  apps: AppsPage,
  measure: MeasurePage,
  version: VersionPage,
  tools: ToolsPage,
} satisfies Record<string, ComponentType<PageProps>>;

export type PageName = 'settings' | 'model' | 'voice' | 'speed' | 'button' | 'preferences' | 'access' | 'apps' | 'measure' | 'version' | 'tools';

export type PageProps = { open: (page: PageName) => void; onBack: () => void; updates: Updates };

export default function App() {
  return (
    <SafeAreaProvider>
      <Pages />
    </SafeAreaProvider>
  );
}

/** Las páginas abiertas, una encima de otra. Sin ninguna se ve el inicio. */
function Pages() {
  const theme = useTheme();
  const isDark = useIsDark();
  const updates = useUpdates();
  const [opened, setOpened] = useState<PageName[]>([]);
  const page = opened.at(-1);

  const open = (next: PageName) => setOpened([...opened, next]);
  const onBack = () => setOpened(opened.slice(0, -1));

  // El gesto de ir atrás de Android cierra la página, y desde el inicio sale de la app.
  useEffect(() => {
    if (page === undefined) return;
    const subscription = BackHandler.addEventListener('hardwareBackPress', () => {
      onBack();
      return true;
    });
    return () => subscription.remove();
  });

  const Current = page === undefined ? Main : PAGES[page];
  return (
    <KeyboardAvoidingView behavior="padding" style={[styles.screen, { backgroundColor: theme.background }]}>
      <StatusBar style={isDark ? 'light' : 'dark'} />
      <Current open={open} onBack={onBack} updates={updates} />
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1 },
});
