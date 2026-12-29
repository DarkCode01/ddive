import type { ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

export const colors = {
  text: '#111111',
  quiet: '#525252',
  line: '#d4d4d4',
  primary: '#1d4ed8',
  danger: '#b91c1c',
  surface: '#f5f5f5',
};

type ButtonProps = {
  title: string;
  onPress: () => void;
  kind?: 'primary' | 'plain' | 'danger';
  disabled?: boolean;
};

export function Button({ title, onPress, kind = 'primary', disabled = false }: ButtonProps) {
  const background = kind === 'primary' ? colors.primary : kind === 'danger' ? colors.danger : '#fff';
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled }}
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        { backgroundColor: background, opacity: disabled ? 0.45 : pressed ? 0.8 : 1 },
        kind === 'plain' && styles.plain,
      ]}
    >
      <Text style={[styles.buttonText, kind === 'plain' && { color: colors.text }]}>{title}</Text>
    </Pressable>
  );
}

export function Card({ title, children }: { title?: string; children: ReactNode }) {
  return (
    <View style={styles.card}>
      {title !== undefined && <Text style={styles.cardTitle}>{title}</Text>}
      {children}
    </View>
  );
}

export function Body({ children, quiet = false }: { children: ReactNode; quiet?: boolean }) {
  return <Text style={[styles.body, quiet && { color: colors.quiet }]}>{children}</Text>;
}

export function ErrorText({ children }: { children: string | null }) {
  if (children === null) return null;
  return <Text style={[styles.body, { color: colors.danger }]}>{children}</Text>;
}

export function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}

export const styles = StyleSheet.create({
  button: { borderRadius: 12, paddingVertical: 14, paddingHorizontal: 16, alignItems: 'center' },
  plain: { borderWidth: 1, borderColor: colors.line },
  buttonText: { fontSize: 16, fontWeight: '600', color: '#fff' },
  card: { borderWidth: 1, borderColor: colors.line, borderRadius: 12, padding: 16, gap: 12 },
  cardTitle: { fontSize: 16, fontWeight: '700', color: colors.text },
  body: { fontSize: 16, lineHeight: 22, color: colors.text },
  mono: { fontSize: 13, lineHeight: 19, color: colors.text, fontFamily: 'monospace' },
  input: {
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: 12,
    padding: 12,
    fontSize: 16,
    color: colors.text,
    backgroundColor: '#fff',
  },
});
