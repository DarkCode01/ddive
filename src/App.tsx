import { StatusBar } from 'expo-status-bar';
import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import PhoneAgent from '../modules/phone-agent';

// Estas dos llamadas van a Kotlin y vuelven en el momento, sin await.
const phone = PhoneAgent.getPhoneInfo();

export default function App() {
  const [greeting, setGreeting] = useState<string | null>(null);

  return (
    <View style={styles.screen}>
      <StatusBar style="dark" />
      <Text style={styles.title}>{phone.appName}</Text>

      <View style={styles.card}>
        <Text style={styles.label}>Tu teléfono</Text>
        <Text style={styles.value}>
          {phone.manufacturer} {phone.model}
        </Text>
        <Text style={styles.value}>
          Android {phone.androidVersion} (API {phone.apiLevel})
        </Text>
      </View>

      <Pressable
        accessibilityRole="button"
        onPress={() => setGreeting(PhoneAgent.hello('Jose'))}
        style={({ pressed }) => [styles.button, pressed && styles.buttonPressed]}
      >
        <Text style={styles.buttonText}>Saludar desde Kotlin</Text>
      </Pressable>

      {greeting !== null && <Text style={styles.greeting}>{greeting}</Text>}
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: '#fff', padding: 24, paddingTop: 96, gap: 20 },
  title: { fontSize: 32, fontWeight: '700', color: '#111' },
  card: { borderWidth: 1, borderColor: '#d4d4d4', borderRadius: 12, padding: 16, gap: 4 },
  label: { fontSize: 14, color: '#525252' },
  value: { fontSize: 18, color: '#111' },
  button: { backgroundColor: '#1d4ed8', borderRadius: 12, padding: 16, alignItems: 'center' },
  buttonPressed: { opacity: 0.8 },
  buttonText: { fontSize: 16, fontWeight: '600', color: '#fff' },
  greeting: { fontSize: 18, color: '#111' },
});
