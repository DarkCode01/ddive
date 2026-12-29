import { StatusBar } from 'expo-status-bar';
import { useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';

import PhoneAgent from '../modules/phone-agent';
import { DebugScreen } from './screens/DebugScreen';
import { MeasureScreen } from './screens/MeasureScreen';
import { SettingsScreen } from './screens/SettingsScreen';
import { TaskScreen } from './screens/TaskScreen';
import { ServiceCard, useServiceOn } from './ServiceCard';
import { Body, colors } from './ui';

const phone = PhoneAgent.getPhoneInfo();

const TABS = [
  { key: 'task', title: 'Tarea', Screen: TaskScreen },
  { key: 'settings', title: 'Ajustes', Screen: SettingsScreen },
  { key: 'measure', title: 'Medir', Screen: MeasureScreen },
  { key: 'debug', title: 'Depurar', Screen: DebugScreen },
] as const;

type TabKey = (typeof TABS)[number]['key'];

export default function App() {
  const serviceOn = useServiceOn();
  const [tab, setTab] = useState<TabKey>(TABS[0].key);

  return (
    <View style={styles.screen}>
      <StatusBar style="dark" />
      <View style={styles.header}>
        <Text style={styles.title}>{phone.appName}</Text>
        <Body quiet>
          {phone.manufacturer} {phone.model}, Android {phone.androidVersion}
        </Body>
        <View style={styles.tabs} accessibilityRole="tablist">
          {TABS.map(({ key, title }) => (
            <Pressable
              key={key}
              accessibilityRole="tab"
              accessibilityState={{ selected: key === tab }}
              onPress={() => setTab(key)}
              style={[styles.tab, key === tab && styles.tabOn]}
            >
              <Text style={[styles.tabText, key === tab && styles.tabTextOn]}>{title}</Text>
            </Pressable>
          ))}
        </View>
      </View>
      {/* Las pestañas siguen montadas al cambiar, para no perder lo que estabas haciendo. */}
      {TABS.map(({ key, Screen }) => (
        <ScrollView
          key={key}
          contentContainerStyle={styles.content}
          keyboardShouldPersistTaps="handled"
          style={{ display: key === tab ? 'flex' : 'none' }}
        >
          {!serviceOn && <ServiceCard appName={phone.appName} />}
          <Screen />
        </ScrollView>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: '#fff' },
  header: { paddingHorizontal: 20, paddingTop: 56, paddingBottom: 12, gap: 4 },
  title: { fontSize: 28, fontWeight: '700', color: colors.text },
  tabs: { flexDirection: 'row', gap: 8, marginTop: 8 },
  tab: { paddingVertical: 10, paddingHorizontal: 14, borderRadius: 20, backgroundColor: colors.surface },
  tabOn: { backgroundColor: colors.text },
  tabText: { fontSize: 15, fontWeight: '600', color: colors.text },
  tabTextOn: { color: '#fff' },
  content: { padding: 20, paddingTop: 8, paddingBottom: 64, gap: 16 },
});
