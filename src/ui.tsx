import { type ReactNode, useEffect, useRef, useState } from 'react';
import {
  Animated,
  Easing,
  Pressable,
  type StyleProp,
  StyleSheet,
  Switch,
  Text,
  TextInput,
  type TextInputProps,
  type TextStyle,
  View,
  type ViewStyle,
} from 'react-native';

import { type Theme, useTheme } from './theme';

type TextProps = { children: ReactNode; style?: StyleProp<TextStyle>; selectable?: boolean };

export function Title({ children, style }: TextProps) {
  return <Text style={[styles.title, { color: useTheme().text }, style]}>{children}</Text>;
}

export function Body({ children, style, selectable }: TextProps) {
  return (
    <Text selectable={selectable} style={[styles.body, { color: useTheme().text }, style]}>
      {children}
    </Text>
  );
}

export function Note({ children, style }: TextProps) {
  return <Text style={[styles.note, { color: useTheme().quiet }, style]}>{children}</Text>;
}

export function ErrorText({ children }: { children: string | null }) {
  const theme = useTheme();
  if (children === null) return null;
  return <Body style={{ color: theme.bad }}>{children}</Body>;
}

export function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}

type ButtonProps = {
  title: string;
  onPress: () => void;
  kind?: 'primary' | 'plain' | 'danger';
  disabled?: boolean;
  /** Estira el botón para llenar la fila. */
  wide?: boolean;
};

export function Button({ title, onPress, kind = 'plain', disabled = false, wide = false }: ButtonProps) {
  const theme = useTheme();
  const [background, color] = {
    primary: [theme.accent, theme.onAccent],
    plain: [theme.soft, theme.text],
    danger: [theme.bad, theme.surface],
  }[kind];
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled }}
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        wide && { flex: 1 },
        { backgroundColor: background, opacity: disabled ? 0.4 : pressed ? 0.75 : 1 },
      ]}
    >
      <Text style={[styles.buttonText, { color }]}>{title}</Text>
    </Pressable>
  );
}

/** Un bloque con título. Lo de adentro va separado por espacio, no por más cajas. */
export function Section({ title, children }: { title?: string; children: ReactNode }) {
  const theme = useTheme();
  return (
    <View style={[styles.section, { backgroundColor: theme.surface }]}>
      {title !== undefined && <Title>{title}</Title>}
      {children}
    </View>
  );
}

type SwitchRowProps = {
  label: string;
  note?: string;
  value: boolean;
  onChange: (value: boolean) => void;
  disabled?: boolean;
};

export function SwitchRow({ label, note, value, onChange, disabled = false }: SwitchRowProps) {
  const theme = useTheme();
  return (
    <View style={styles.row}>
      <View style={styles.fill}>
        <Body style={disabled && { color: theme.quiet }}>{label}</Body>
        {note !== undefined && <Note>{note}</Note>}
      </View>
      <Switch
        accessibilityLabel={label}
        disabled={disabled}
        onValueChange={onChange}
        thumbColor={value ? theme.onAccent : theme.surface}
        trackColor={{ true: theme.accent, false: theme.line }}
        value={value}
      />
    </View>
  );
}

export function Field({ style, ...props }: TextInputProps) {
  const theme = useTheme();
  return (
    <TextInput
      cursorColor={theme.accent}
      placeholderTextColor={theme.quiet}
      style={[styles.field, { backgroundColor: theme.soft, color: theme.text }, style]}
      {...props}
    />
  );
}

/** Para elegir una entre pocas opciones. La marca se desliza de una a otra. */
export function Segments<Key extends string>(props: {
  options: readonly { key: Key; title: string }[];
  selected: Key;
  onSelect: (key: Key) => void;
  role?: 'tab' | 'radio';
}) {
  const { options, selected, onSelect, role = 'radio' } = props;
  const theme = useTheme();
  const [width, setWidth] = useState(0);
  const index = options.findIndex(({ key }) => key === selected);
  const position = useRef(new Animated.Value(index)).current;

  useEffect(() => {
    Animated.spring(position, { toValue: index, useNativeDriver: true, bounciness: 3, speed: 16 }).start();
  }, [index, position]);

  const step = (width - 2 * SEGMENT_PADDING) / options.length;
  return (
    <View
      accessibilityRole={role === 'tab' ? 'tablist' : 'radiogroup'}
      onLayout={(event) => setWidth(event.nativeEvent.layout.width)}
      style={[styles.segments, { backgroundColor: theme.soft }]}
    >
      {width > 0 && (
        <Animated.View
          style={[
            styles.thumb,
            { width: step, backgroundColor: theme.surface, transform: [{ translateX: Animated.multiply(position, step) }] },
          ]}
        />
      )}
      {options.map(({ key, title }) => (
        <Pressable
          key={key}
          accessibilityRole={role}
          accessibilityState={role === 'tab' ? { selected: key === selected } : { checked: key === selected }}
          onPress={() => onSelect(key)}
          style={styles.segment}
        >
          <Text style={[styles.segmentText, { color: key === selected ? theme.text : theme.quiet }]}>{title}</Text>
        </Pressable>
      ))}
    </View>
  );
}

/** La marca de Ddive, un aro con un punto. Late mientras trabaja, igual que en la barra de encima. */
export function Mark({ size = 22, color, working = false }: { size?: number; color: string; working?: boolean }) {
  const opacity = useRef(new Animated.Value(1)).current;

  useEffect(() => {
    if (!working) {
      opacity.setValue(1);
      return;
    }
    const to = (toValue: number) =>
      Animated.timing(opacity, { toValue, duration: 700, easing: Easing.inOut(Easing.quad), useNativeDriver: true });
    const loop = Animated.loop(Animated.sequence([to(0.35), to(1)]));
    loop.start();
    return () => loop.stop();
  }, [working, opacity]);

  const ring: ViewStyle = { width: size, height: size, borderRadius: size / 2, borderWidth: size * 0.09, borderColor: color };
  const dot: ViewStyle = { width: size * 0.34, height: size * 0.34, borderRadius: size, backgroundColor: color };
  return (
    <Animated.View style={[styles.center, ring, { opacity }]}>
      <View style={dot} />
    </Animated.View>
  );
}

/** Hace aparecer su contenido con un movimiento corto. */
export function Appear({ children }: { children: ReactNode }) {
  const progress = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    Animated.timing(progress, {
      toValue: 1,
      duration: 240,
      easing: Easing.out(Easing.cubic),
      useNativeDriver: true,
    }).start();
  }, [progress]);
  const translateY = progress.interpolate({ inputRange: [0, 1], outputRange: [10, 0] });
  return <Animated.View style={{ opacity: progress, transform: [{ translateY }] }}>{children}</Animated.View>;
}

export type { Theme };

const SEGMENT_PADDING = 4;

export const styles = StyleSheet.create({
  title: { fontSize: 18, lineHeight: 24, fontWeight: '600' },
  body: { fontSize: 16, lineHeight: 23 },
  note: { fontSize: 14, lineHeight: 20 },
  mono: { fontSize: 13, lineHeight: 19, fontFamily: 'monospace' },
  button: { minHeight: 48, borderRadius: 24, paddingHorizontal: 20, alignItems: 'center', justifyContent: 'center' },
  buttonText: { fontSize: 16, fontWeight: '600' },
  section: { borderRadius: 24, padding: 20, gap: 14 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 48 },
  fill: { flex: 1 },
  center: { alignItems: 'center', justifyContent: 'center' },
  field: { borderRadius: 16, paddingHorizontal: 16, paddingVertical: 12, fontSize: 16 },
  segments: { flexDirection: 'row', borderRadius: 24, padding: SEGMENT_PADDING },
  segment: { flex: 1, minHeight: 40, alignItems: 'center', justifyContent: 'center' },
  segmentText: { fontSize: 15, fontWeight: '600' },
  thumb: { position: 'absolute', top: SEGMENT_PADDING, bottom: SEGMENT_PADDING, left: SEGMENT_PADDING, borderRadius: 20 },
});
