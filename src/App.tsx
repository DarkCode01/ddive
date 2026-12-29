import { StatusBar } from 'expo-status-bar';
import { ScrollView, StyleSheet, Text } from 'react-native';

import PhoneAgent from '../modules/phone-agent';
import { DebugScreen } from './screens/DebugScreen';
import { ServiceCard, useServiceOn } from './ServiceCard';
import { Body, colors } from './ui';

const phone = PhoneAgent.getPhoneInfo();

export default function App() {
  const serviceOn = useServiceOn();

  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <StatusBar style="dark" />
      <Text style={styles.title}>{phone.appName}</Text>
      <Body quiet>
        {phone.manufacturer} {phone.model}, Android {phone.androidVersion}
      </Body>
      {serviceOn ? <DebugScreen /> : <ServiceCard appName={phone.appName} />}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: '#fff' },
  content: { padding: 20, paddingTop: 64, paddingBottom: 64, gap: 16 },
  title: { fontSize: 28, fontWeight: '700', color: colors.text },
});
